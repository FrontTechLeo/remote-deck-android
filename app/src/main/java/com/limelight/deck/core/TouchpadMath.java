package com.limelight.deck.core;

/**
 * Pure math utilities for the Remote Deck trackpad and split viewport.
 * Ported directly from paseo-remote-deck/client/touchpad-math.ts (without ROI crop helpers,
 * since Artemis renders 60/120fps hardware-decoded video and zooms locally on the GPU).
 */
public final class TouchpadMath {
    public static final double MIN_SPLIT_RATIO = 0.24;
    public static final double MAX_SPLIT_RATIO = 0.68;
    public static final double DEFAULT_SPLIT_RATIO = 0.40;
    public static final double DEFAULT_PAD_WIDTH = 320.0;
    public static final double DEFAULT_DISPLAY_WIDTH = 1920.0;
    public static final double DEFAULT_SCROLL_SPEED = 1.8;

    private TouchpadMath() {
    }

    public static final class Delta {
        public final double dx;
        public final double dy;

        public Delta(double dx, double dy) {
            this.dx = dx;
            this.dy = dy;
        }
    }

    public static final class IntDelta {
        public final int dx;
        public final int dy;

        public IntDelta(int dx, int dy) {
            this.dx = dx;
            this.dy = dy;
        }
    }

    /**
     * Converts a touch displacement (in dp/points) on the trackpad into host desktop pixel deltas.
     * Uses the live trackpad width and host display width so default MEDIUM spans the full
     * screen in one left-to-right swipe, while staying steady on slow movements.
     */
    public static Delta computeTrackpadDelta(
            double rawDx,
            double rawDy,
            SensitivityPreset sensitivity,
            boolean precision,
            double dtMs,
            double padWidth,
            double displayWidth
    ) {
        double distance = Math.hypot(rawDx, rawDy);
        if (distance == 0.0 || !Double.isFinite(distance)) {
            return new Delta(0.0, 0.0);
        }

        SensitivityPreset presetEnum = sensitivity != null ? sensitivity : SensitivityPreset.MEDIUM;
        double safePadWidth = Math.max(120.0, padWidth > 0.0 ? padWidth : DEFAULT_PAD_WIDTH);
        double safeDisplayWidth = Math.max(640.0, displayWidth > 0.0 ? displayWidth : DEFAULT_DISPLAY_WIDTH);
        // Base gain where 90% of the trackpad width crosses 100% of the host display width.
        double fullSpanGain = safeDisplayWidth / (safePadWidth * 0.9);

        if (precision) {
            // Sniper/fine mode: linear ultra-steady slow gain (~0.14x of full-span, clamped for comfort).
            double gain = Math.max(0.55, Math.min(1.6, fullSpanGain * 0.14));
            return new Delta(rawDx * gain, rawDy * gain);
        }

        double dt = Math.max(8.0, Math.min(64.0, dtMs > 0.0 ? dtMs : 16.0));
        double speed = distance / dt; // points per ms
        // Gentle acceleration curve:
        // ~0.46x at slow crawl for precision, ~1.0x at normal drag (~0.35 pt/ms), up to ~1.55x on brisk flick.
        double accel = Math.min(1.55, 0.46 + Math.pow(speed, 0.65) * 1.08);
        double gain = fullSpanGain * presetEnum.factor * accel;
        return new Delta(rawDx * gain, rawDy * gain);
    }

    /**
     * Maps finger scroll drag (in dp/points) to host scroll deltas.
     * Natural scrolling moves content with the finger (dragging up scrolls down).
     */
    public static Delta computeScrollDelta(
            double rawDx,
            double rawDy,
            boolean natural,
            boolean fine,
            double speed
    ) {
        double direction = natural ? -1.0 : 1.0;
        double safeSpeed = speed > 0.0 ? speed : DEFAULT_SCROLL_SPEED;
        double scale = safeSpeed * (fine ? 0.4 : 1.0);
        return new Delta(rawDx * scale * direction, rawDy * scale * direction);
    }

    /**
     * Clamps the phone portrait split-screen top viewport ratio so neither video nor controls disappear.
     */
    public static double clampSplitRatio(double ratio) {
        if (!Double.isFinite(ratio)) {
            return DEFAULT_SPLIT_RATIO;
        }
        return Math.max(MIN_SPLIT_RATIO, Math.min(MAX_SPLIT_RATIO, ratio));
    }

    /**
     * Accumulates fractional pointer or high-resolution scroll deltas so slow precision drags
     * never lose sub-pixel remainders when rounding down to protocol short integers.
     */
    public static final class SubpixelAccumulator {
        private double remX = 0.0;
        private double remY = 0.0;

        public IntDelta push(double dx, double dy) {
            if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
                return new IntDelta(0, 0);
            }
            remX += dx;
            remY += dy;
            int outX = (int) remX; // truncate toward zero
            int outY = (int) remY;
            remX -= outX;
            remY -= outY;
            return new IntDelta(outX, outY);
        }

        public void reset() {
            remX = 0.0;
            remY = 0.0;
        }

        public double getRemainderX() {
            return remX;
        }

        public double getRemainderY() {
            return remY;
        }
    }
}
