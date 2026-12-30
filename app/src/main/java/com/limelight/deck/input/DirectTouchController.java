package com.limelight.deck.input;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.limelight.deck.bridge.DeckSessionBridge;

/**
 * Direct-touch controller for tablets and quick button taps:
 * - Single finger points & clicks at absolute normalized host coordinates (0..1)
 * - Two-finger pinch zooms & pans the local GPU viewport container (1x..4x), cleanly decoupled from clicks
 */
public final class DirectTouchController implements View.OnTouchListener {
    private static final float MIN_SCALE = 1.0f;
    private static final float MAX_SCALE = 4.0f;
    private static final long TAP_TIMEOUT_MS = 230L;
    private static final float TAP_SLOP_DP = 10f;

    public interface ViewportTransformCallback {
        void onTransformChanged(float scale, float panX, float panY);
    }

    private final DeckInputDispatcher dispatcher;
    private final StylusHandler stylusHandler;
    private final ScaleGestureDetector scaleDetector;
    private final ViewportTransformCallback transformCallback;
    private final float density;

    private float scale = 1.0f;
    private float panX = 0f;
    private float panY = 0f;

    private boolean multiTouchActive = false;
    private boolean moved = false;
    private boolean draggingLeft = false;
    private float downX;
    private float downY;
    private float lastMidX;
    private float lastMidY;
    private long downTimeMs;

    public DirectTouchController(
            Context context,
            DeckInputDispatcher dispatcher,
            StylusHandler stylusHandler,
            float density,
            ViewportTransformCallback transformCallback
    ) {
        this.dispatcher = dispatcher;
        this.stylusHandler = stylusHandler;
        this.density = density > 0f ? density : 1f;
        this.transformCallback = transformCallback;
        this.scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float nextScale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale * detector.getScaleFactor()));
                scale = nextScale;
                if (scale <= 1.01f) {
                    scale = 1.0f;
                    panX = 0f;
                    panY = 0f;
                }
                emitTransform();
                return true;
            }
        });
    }

    public void setViewportZoom(float newScale) {
        this.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, newScale));
        if (this.scale <= 1.01f) {
            this.scale = 1.0f;
            this.panX = 0f;
            this.panY = 0f;
        }
        emitTransform();
    }

    public float getScale() {
        return scale;
    }

    public void resetZoom() {
        setViewportZoom(1.0f);
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (stylusHandler != null && stylusHandler.handle(view, event)) {
            return true;
        }

        scaleDetector.onTouchEvent(event);
        int action = event.getActionMasked();
        float w = Math.max(1f, view.getWidth());
        float h = Math.max(1f, view.getHeight());

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                view.requestUnbufferedDispatch(event);
                downX = event.getX();
                downY = event.getY();
                downTimeMs = event.getEventTime();
                multiTouchActive = false;
                moved = false;
                draggingLeft = false;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2) {
                    multiTouchActive = true;
                    if (draggingLeft) {
                        draggingLeft = false;
                        if (!dispatcher.isDragLocked()) {
                            dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, false);
                        }
                    }
                    lastMidX = (event.getX(0) + event.getX(1)) * 0.5f;
                    lastMidY = (event.getY(0) + event.getY(1)) * 0.5f;
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (multiTouchActive && event.getPointerCount() >= 2) {
                    float midX = (event.getX(0) + event.getX(1)) * 0.5f;
                    float midY = (event.getY(0) + event.getY(1)) * 0.5f;
                    if (scale > 1.01f) {
                        float maxPanX = (w * (scale - 1f)) * 0.5f;
                        float maxPanY = (h * (scale - 1f)) * 0.5f;
                        panX = clamp(panX + (midX - lastMidX), -maxPanX, maxPanX);
                        panY = clamp(panY + (midY - lastMidY), -maxPanY, maxPanY);
                        emitTransform();
                    }
                    lastMidX = midX;
                    lastMidY = midY;
                    return true;
                }

                if (!multiTouchActive && event.getPointerCount() == 1) {
                    float distDp = (float) (Math.hypot(event.getX() - downX, event.getY() - downY) / density);
                    if (!moved && distDp > TAP_SLOP_DP) {
                        moved = true;
                        draggingLeft = true;
                        dispatcher.moveAbsolute(clamp01(downX / w), clamp01(downY / h));
                        dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, true);
                    }
                    if (draggingLeft) {
                        dispatcher.moveAbsolute(clamp01(event.getX() / w), clamp01(event.getY() / h));
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (draggingLeft) {
                    draggingLeft = false;
                    if (!dispatcher.isDragLocked()) {
                        dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, false);
                    }
                } else if (!multiTouchActive && !moved && (event.getEventTime() - downTimeMs) <= TAP_TIMEOUT_MS) {
                    dispatcher.moveAbsolute(clamp01(event.getX() / w), clamp01(event.getY() / h));
                    dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 1);
                }
                multiTouchActive = false;
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (draggingLeft) {
                    draggingLeft = false;
                    if (!dispatcher.isDragLocked()) {
                        dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, false);
                    }
                }
                multiTouchActive = false;
                return true;

            default:
                return false;
        }
    }

    private void emitTransform() {
        if (transformCallback != null) {
            transformCallback.onTransformChanged(scale, panX, panY);
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return clamp(value, 0f, 1f);
    }
}
