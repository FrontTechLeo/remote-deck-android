package com.limelight.deck.core;

/**
 * Pure geometry helpers for clamping freely draggable floating panels/pills inside the
 * visible screen bounds (including IME bottom inset) and persisting normalized positions.
 */
public final class FloatingBoundsMath {
    private FloatingBoundsMath() {
    }

    public static final class Bounds {
        public final float minX;
        public final float maxX;
        public final float minY;
        public final float maxY;

        public Bounds(float minX, float maxX, float minY, float maxY) {
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
        }
    }

    public static Bounds computeSafeBounds(
            int parentWidth,
            int parentHeight,
            int viewWidth,
            int viewHeight,
            int marginPx,
            int bottomInsetPx
    ) {
        float safeMargin = Math.max(0, marginPx);
        float safeBottomInset = Math.max(0, bottomInsetPx);
        float maxX = Math.max(safeMargin, parentWidth - viewWidth - safeMargin);
        float maxY = Math.max(safeMargin, parentHeight - safeBottomInset - viewHeight - safeMargin);
        return new Bounds(safeMargin, maxX, safeMargin, maxY);
    }

    public static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            return max;
        }
        return Math.max(min, Math.min(max, value));
    }

    public static float fractionToPosition(float fraction, float min, float max) {
        if (max <= min) {
            return min;
        }
        float safeFrac = Float.isFinite(fraction) ? clamp(fraction, 0f, 1f) : 1f;
        return min + (max - min) * safeFrac;
    }

    public static float positionToFraction(float position, float min, float max) {
        if (max <= min || !Float.isFinite(position)) {
            return 0f;
        }
        return clamp((position - min) / (max - min), 0f, 1f);
    }

    public static boolean exceedsSlop(float dx, float dy, float slopPx) {
        float threshold = Math.max(0f, slopPx);
        return Math.hypot(dx, dy) > threshold;
    }
}
