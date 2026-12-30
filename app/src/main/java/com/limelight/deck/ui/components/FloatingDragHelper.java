package com.limelight.deck.ui.components;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.core.FloatingBoundsMath;
import com.limelight.deck.ui.DeckTheme;

/**
 * Reusable drag engine for floating Remote Deck pills and expanded panels.
 * Separates taps from drags using scaled touch slop, clamps to visible bounds
 * (respecting IME bottom inset), and persists normalized (0..1) coordinates.
 */
public final class FloatingDragHelper {

    @FunctionalInterface
    public interface IntSupplier {
        int getAsInt();
    }

    public interface PositionListener {
        void onPositionSaved(float fracX, float fracY);
    }

    private FloatingDragHelper() {
    }

    /**
     * LinearLayout whose empty surface or dragged motion moves the whole pill freely
     * while preserving normal click handling on child buttons during taps.
     */
    public static class DraggableLinearLayout extends LinearLayout {
        private final int marginPx;
        private final int touchSlop;
        private IntSupplier bottomInsetSupplier;
        private PositionListener onSaved;

        private float downRawX;
        private float downRawY;
        private float startX;
        private float startY;
        private boolean dragging;

        public DraggableLinearLayout(
                Context context,
                int marginPx,
                IntSupplier bottomInsetSupplier,
                PositionListener onSaved
        ) {
            super(context);
            this.marginPx = marginPx;
            this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            this.bottomInsetSupplier = bottomInsetSupplier;
            this.onSaved = onSaved;
        }

        public void setOnSaved(PositionListener onSaved) {
            this.onSaved = onSaved;
        }

        public void setBottomInsetSupplier(IntSupplier bottomInsetSupplier) {
            this.bottomInsetSupplier = bottomInsetSupplier;
        }

        public void applySavedOrDefault(float[] savedFrac, float defaultFracX, float defaultFracY) {
            final float fracX = (savedFrac != null && savedFrac.length >= 2) ? savedFrac[0] : defaultFracX;
            final float fracY = (savedFrac != null && savedFrac.length >= 2) ? savedFrac[1] : defaultFracY;
            if (!isReadyForBounds(this)) {
                post(() -> applyNormalizedPositionImmediate(this, marginPx, getBottomInset(), fracX, fracY));
                return;
            }
            applyNormalizedPositionImmediate(this, marginPx, getBottomInset(), fracX, fracY);
        }

        public void reclamp() {
            if (!isReadyForBounds(this)) {
                post(() -> reclampImmediate(this, marginPx, getBottomInset()));
                return;
            }
            reclampImmediate(this, marginPx, getBottomInset());
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = ev.getRawX();
                    downRawY = ev.getRawY();
                    startX = getX();
                    startY = getY();
                    dragging = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && FloatingBoundsMath.exceedsSlop(
                            ev.getRawX() - downRawX,
                            ev.getRawY() - downRawY,
                            touchSlop
                    )) {
                        dragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = ev.getRawX();
                    downRawY = ev.getRawY();
                    startX = getX();
                    startY = getY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    if (!dragging && FloatingBoundsMath.exceedsSlop(dx, dy, touchSlop)) {
                        dragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    if (dragging) {
                        moveClamped(this, startX + dx, startY + dy, marginPx, getBottomInset());
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        savePosition(this, marginPx, getBottomInset(), onSaved);
                    } else {
                        performClick();
                    }
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        private int getBottomInset() {
            return bottomInsetSupplier != null ? Math.max(0, bottomInsetSupplier.getAsInt()) : 0;
        }
    }

    /**
     * Attaches free X/Y drag behavior to a grip or header handle view that moves targetView.
     * Clickable child buttons inside a header consume ACTION_DOWN themselves and stay unaffected.
     */
    public static void attachHandleDrag(
            View handleView,
            View targetView,
            int marginPx,
            IntSupplier bottomInsetSupplier,
            PositionListener onSaved
    ) {
        if (handleView == null || targetView == null) {
            return;
        }
        final int touchSlop = ViewConfiguration.get(handleView.getContext()).getScaledTouchSlop();
        final float[] downRaw = new float[2];
        final float[] startPos = new float[2];
        final boolean[] dragging = new boolean[1];

        handleView.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downRaw[0] = ev.getRawX();
                    downRaw[1] = ev.getRawY();
                    startPos[0] = targetView.getX();
                    startPos[1] = targetView.getY();
                    dragging[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = ev.getRawX() - downRaw[0];
                    float dy = ev.getRawY() - downRaw[1];
                    if (!dragging[0] && FloatingBoundsMath.exceedsSlop(dx, dy, touchSlop)) {
                        dragging[0] = true;
                        if (handleView.getParent() != null) {
                            handleView.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    }
                    if (dragging[0]) {
                        int inset = bottomInsetSupplier != null ? Math.max(0, bottomInsetSupplier.getAsInt()) : 0;
                        moveClamped(targetView, startPos[0] + dx, startPos[1] + dy, marginPx, inset);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging[0]) {
                        int inset = bottomInsetSupplier != null ? Math.max(0, bottomInsetSupplier.getAsInt()) : 0;
                        savePosition(targetView, marginPx, inset, onSaved);
                    } else {
                        v.performClick();
                    }
                    dragging[0] = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging[0] = false;
                    return true;
                default:
                    return false;
            }
        });
    }

    public static void applyNormalizedPosition(
            View targetView,
            int marginPx,
            int bottomInsetPx,
            float fracX,
            float fracY
    ) {
        if (targetView == null) {
            return;
        }
        if (!isReadyForBounds(targetView)) {
            targetView.post(() -> applyNormalizedPositionImmediate(targetView, marginPx, bottomInsetPx, fracX, fracY));
            return;
        }
        applyNormalizedPositionImmediate(targetView, marginPx, bottomInsetPx, fracX, fracY);
    }

    public static void reclamp(View targetView, int marginPx, int bottomInsetPx) {
        if (targetView == null) {
            return;
        }
        if (!isReadyForBounds(targetView)) {
            targetView.post(() -> reclampImmediate(targetView, marginPx, bottomInsetPx));
            return;
        }
        reclampImmediate(targetView, marginPx, bottomInsetPx);
    }

    public static TextView createDragGrip(Context context) {
        TextView grip = new TextView(context);
        grip.setText("⋮⋮");
        grip.setTextColor(DeckTheme.TEXT_MUTED);
        grip.setTextSize(13f);
        grip.setGravity(Gravity.CENTER);
        grip.setContentDescription("拖动调整位置");
        int ph = DeckTheme.dp(context, 4f);
        grip.setPadding(ph, 0, ph, 0);
        return grip;
    }

    private static boolean isReadyForBounds(View targetView) {
        if (!(targetView.getParent() instanceof View)) {
            return false;
        }
        View parent = (View) targetView.getParent();
        return parent.getWidth() > 0
                && parent.getHeight() > 0
                && targetView.getWidth() > 0
                && targetView.getHeight() > 0;
    }

    private static void applyNormalizedPositionImmediate(
            View targetView,
            int marginPx,
            int bottomInsetPx,
            float fracX,
            float fracY
    ) {
        if (!isReadyForBounds(targetView)) {
            return;
        }
        View parent = (View) targetView.getParent();
        FloatingBoundsMath.Bounds b = FloatingBoundsMath.computeSafeBounds(
                parent.getWidth(),
                parent.getHeight(),
                targetView.getWidth(),
                targetView.getHeight(),
                marginPx,
                bottomInsetPx
        );
        targetView.setX(FloatingBoundsMath.fractionToPosition(fracX, b.minX, b.maxX));
        targetView.setY(FloatingBoundsMath.fractionToPosition(fracY, b.minY, b.maxY));
    }

    private static void reclampImmediate(View targetView, int marginPx, int bottomInsetPx) {
        if (!isReadyForBounds(targetView)) {
            return;
        }
        moveClamped(targetView, targetView.getX(), targetView.getY(), marginPx, bottomInsetPx);
    }

    private static void moveClamped(View targetView, float desiredX, float desiredY, int marginPx, int bottomInsetPx) {
        if (!isReadyForBounds(targetView)) {
            return;
        }
        View parent = (View) targetView.getParent();
        FloatingBoundsMath.Bounds b = FloatingBoundsMath.computeSafeBounds(
                parent.getWidth(),
                parent.getHeight(),
                targetView.getWidth(),
                targetView.getHeight(),
                marginPx,
                bottomInsetPx
        );
        targetView.setX(FloatingBoundsMath.clamp(desiredX, b.minX, b.maxX));
        targetView.setY(FloatingBoundsMath.clamp(desiredY, b.minY, b.maxY));
    }

    private static void savePosition(View targetView, int marginPx, int bottomInsetPx, PositionListener onSaved) {
        if (onSaved == null || bottomInsetPx > 0 || !isReadyForBounds(targetView)) {
            return;
        }
        View parent = (View) targetView.getParent();
        FloatingBoundsMath.Bounds b = FloatingBoundsMath.computeSafeBounds(
                parent.getWidth(),
                parent.getHeight(),
                targetView.getWidth(),
                targetView.getHeight(),
                marginPx,
                bottomInsetPx
        );
        float fracX = FloatingBoundsMath.positionToFraction(targetView.getX(), b.minX, b.maxX);
        float fracY = FloatingBoundsMath.positionToFraction(targetView.getY(), b.minY, b.maxY);
        onSaved.onPositionSaved(fracX, fracY);
    }
}
