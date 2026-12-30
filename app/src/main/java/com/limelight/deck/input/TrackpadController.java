package com.limelight.deck.input;

import android.view.MotionEvent;
import android.view.View;

import com.limelight.deck.bridge.DeckSessionBridge;

/**
 * High-refresh native Android trackpad gesture controller.
 * Consumes MotionEvent historical samples for smooth 120Hz cursor motion and supports:
 * - Single-finger relative movement with TouchpadMath acceleration & subpixel accumulation
 * - Precision mode (sniper slow linear gain)
 * - Single tap -> left click
 * - Double tap -> double click
 * - Double-tap & hold drag -> left-button drag (released on lift)
 * - Drag lock compatibility (multiple lifts keep left button held)
 * - Two-finger tap -> right click
 * - Two-finger drag -> smooth high-resolution vertical & horizontal scroll
 */
public final class TrackpadController implements View.OnTouchListener {
    private static final long TAP_TIMEOUT_MS = 230L;
    private static final long DOUBLE_TAP_WINDOW_MS = 280L;
    private static final float TAP_SLOP_DP = 10f;
    private static final float DOUBLE_TAP_SLOP_DP = 26f;
    private static final float DRAG_START_SLOP_DP = 6f;

    public interface DisplayWidthProvider {
        int getDisplayWidthPx();
    }

    public interface TempDragListener {
        void onTempDragChanged(boolean dragging);
    }

    private final DeckInputDispatcher dispatcher;
    private final DisplayWidthProvider displayWidthProvider;
    private final float density;
    private TempDragListener tempDragListener;

    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private long downTimeMs;
    private long lastEventTimeMs;
    private boolean moved;
    private boolean doubleTapCandidate;
    private boolean tempDragging;

    private long lastTapUpTimeMs;
    private float lastTapUpX;
    private float lastTapUpY;

    private boolean twoFingerActive;
    private boolean twoFingerScrolled;
    private long twoFingerDownTimeMs;
    private float twoFingerDownMidX;
    private float twoFingerDownMidY;
    private float lastMidX;
    private float lastMidY;

    public TrackpadController(
            DeckInputDispatcher dispatcher,
            float density,
            DisplayWidthProvider displayWidthProvider
    ) {
        this.dispatcher = dispatcher;
        this.density = density > 0f ? density : 1f;
        this.displayWidthProvider = displayWidthProvider;
    }

    public void setTempDragListener(TempDragListener listener) {
        this.tempDragListener = listener;
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            view.requestUnbufferedDispatch(event);
        }

        float padWidthDp = Math.max(120f, view.getWidth() / density);
        int displayWidthPx = displayWidthProvider != null ? displayWidthProvider.getDisplayWidthPx() : 1920;

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                float x = event.getX();
                float y = event.getY();
                long now = event.getEventTime();

                downX = lastX = x;
                downY = lastY = y;
                downTimeMs = lastEventTimeMs = now;
                moved = false;
                twoFingerActive = false;
                twoFingerScrolled = false;

                boolean withinWindow = (now - lastTapUpTimeMs) <= DOUBLE_TAP_WINDOW_MS;
                boolean withinRadius = distDp(x, y, lastTapUpX, lastTapUpY) <= DOUBLE_TAP_SLOP_DP;
                doubleTapCandidate = withinWindow && withinRadius && !dispatcher.isDragLocked();
                tempDragging = false;
                return true;
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                if (event.getPointerCount() == 2) {
                    if (tempDragging) {
                        endTempDrag();
                    }
                    twoFingerActive = true;
                    twoFingerScrolled = false;
                    twoFingerDownTimeMs = event.getEventTime();
                    twoFingerDownMidX = lastMidX = (event.getX(0) + event.getX(1)) * 0.5f;
                    twoFingerDownMidY = lastMidY = (event.getY(0) + event.getY(1)) * 0.5f;
                    moved = true;
                }
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                if (twoFingerActive && event.getPointerCount() >= 2) {
                    int historySize = event.getHistorySize();
                    for (int h = 0; h < historySize; h++) {
                        float mx = (event.getHistoricalX(0, h) + event.getHistoricalX(1, h)) * 0.5f;
                        float my = (event.getHistoricalY(0, h) + event.getHistoricalY(1, h)) * 0.5f;
                        processTwoFingerMove(mx, my);
                    }
                    float mx = (event.getX(0) + event.getX(1)) * 0.5f;
                    float my = (event.getY(0) + event.getY(1)) * 0.5f;
                    processTwoFingerMove(mx, my);
                    return true;
                }

                if (!twoFingerActive && event.getPointerCount() == 1) {
                    int historySize = event.getHistorySize();
                    for (int h = 0; h < historySize; h++) {
                        float sx = event.getHistoricalX(h);
                        float sy = event.getHistoricalY(h);
                        long st = event.getHistoricalEventTime(h);
                        processSingleMove(sx, sy, st, padWidthDp, displayWidthPx);
                    }
                    processSingleMove(event.getX(), event.getY(), event.getEventTime(), padWidthDp, displayWidthPx);
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                if (twoFingerActive && event.getPointerCount() == 2) {
                    long elapsed = event.getEventTime() - twoFingerDownTimeMs;
                    if (!twoFingerScrolled && elapsed <= TAP_TIMEOUT_MS + 40L) {
                        dispatcher.clickMouse(DeckSessionBridge.MouseButton.RIGHT, 1);
                    }
                    // Remaining finger starts fresh without jumping the cursor
                    int remainingIndex = event.getActionIndex() == 0 ? 1 : 0;
                    lastX = downX = event.getX(remainingIndex);
                    lastY = downY = event.getY(remainingIndex);
                    lastEventTimeMs = event.getEventTime();
                    moved = true;
                    doubleTapCandidate = false;
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                long now = event.getEventTime();
                if (tempDragging) {
                    endTempDrag();
                    lastTapUpTimeMs = 0L;
                } else if (!twoFingerActive && !moved && (now - downTimeMs) <= TAP_TIMEOUT_MS) {
                    if (doubleTapCandidate) {
                        dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 2);
                        lastTapUpTimeMs = 0L;
                    } else {
                        dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 1);
                        lastTapUpTimeMs = now;
                        lastTapUpX = event.getX();
                        lastTapUpY = event.getY();
                    }
                }
                resetGestureFlags();
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                if (tempDragging) {
                    endTempDrag();
                }
                resetGestureFlags();
                return true;
            }

            default:
                return false;
        }
    }

    private void processSingleMove(float x, float y, long eventTimeMs, float padWidthDp, int displayWidthPx) {
        float dxDp = (x - lastX) / density;
        float dyDp = (y - lastY) / density;
        double dtMs = Math.max(4.0, eventTimeMs - lastEventTimeMs);
        lastX = x;
        lastY = y;
        lastEventTimeMs = eventTimeMs;

        float totalDistDp = distDp(x, y, downX, downY);
        if (!moved && totalDistDp > TAP_SLOP_DP) {
            moved = true;
        }

        if (doubleTapCandidate && !tempDragging && totalDistDp > DRAG_START_SLOP_DP) {
            tempDragging = true;
            doubleTapCandidate = false;
            dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, true);
            if (tempDragListener != null) {
                tempDragListener.onTempDragChanged(true);
            }
        }

        if (dxDp != 0f || dyDp != 0f) {
            dispatcher.moveTrackpad(dxDp, dyDp, dtMs, padWidthDp, displayWidthPx);
        }
    }

    private void processTwoFingerMove(float midX, float midY) {
        float dxDp = (midX - lastMidX) / density;
        float dyDp = (midY - lastMidY) / density;
        lastMidX = midX;
        lastMidY = midY;

        if (!twoFingerScrolled && distDp(midX, midY, twoFingerDownMidX, twoFingerDownMidY) > TAP_SLOP_DP) {
            twoFingerScrolled = true;
        }
        if (twoFingerScrolled && (dxDp != 0f || dyDp != 0f)) {
            dispatcher.scrollTrackpad(dxDp, dyDp, dispatcher.isPrecision());
        }
    }

    private void endTempDrag() {
        tempDragging = false;
        if (!dispatcher.isDragLocked()) {
            dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, false);
        }
        if (tempDragListener != null) {
            tempDragListener.onTempDragChanged(false);
        }
    }

    private void resetGestureFlags() {
        twoFingerActive = false;
        twoFingerScrolled = false;
        doubleTapCandidate = false;
        moved = false;
    }

    private float distDp(float x1, float y1, float x2, float y2) {
        return (float) (Math.hypot(x1 - x2, y1 - y2) / density);
    }
}
