package com.limelight.deck;

import com.limelight.deck.core.SensitivityPreset;
import com.limelight.deck.core.TouchpadMath;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TouchpadMathTest {

    @Test
    public void zeroMovementStaysZero() {
        TouchpadMath.Delta d = TouchpadMath.computeTrackpadDelta(0, 0, SensitivityPreset.MEDIUM, false, 16, 320, 1920);
        assertEquals(0.0, d.dx, 1e-9);
        assertEquals(0.0, d.dy, 1e-9);
    }

    @Test
    public void precisionModeIsStrictlySlowerThanNormal() {
        TouchpadMath.Delta normal = TouchpadMath.computeTrackpadDelta(12, 0, SensitivityPreset.MEDIUM, false, 16, 320, 1920);
        TouchpadMath.Delta fine = TouchpadMath.computeTrackpadDelta(12, 0, SensitivityPreset.MEDIUM, true, 16, 320, 1920);
        assertTrue("Expected fine (" + fine.dx + ") < 20% of normal (" + normal.dx + ")", fine.dx < normal.dx * 0.2);
    }

    @Test
    public void defaultMediumSpansFullDisplayWidth() {
        double swipeWidth = 320.0;
        int steps = 18;
        double total1080 = 0.0;
        double total2560 = 0.0;
        for (int i = 0; i < steps; i++) {
            total1080 += TouchpadMath.computeTrackpadDelta(swipeWidth / steps, 0, SensitivityPreset.MEDIUM, false, 16, swipeWidth, 1920).dx;
            total2560 += TouchpadMath.computeTrackpadDelta(swipeWidth / steps, 0, SensitivityPreset.MEDIUM, false, 16, swipeWidth, 2560).dx;
        }
        assertTrue("Expected 1080p full swipe >= 1920px, got " + total1080, total1080 >= 1920.0);
        assertTrue("Expected 2560p full swipe >= 2560px, got " + total2560, total2560 >= 2560.0);
    }

    @Test
    public void sensitivityPresetsIncreaseMonotonically() {
        double slow = TouchpadMath.computeTrackpadDelta(10, 0, SensitivityPreset.SLOW, false, 16, 320, 1920).dx;
        double med = TouchpadMath.computeTrackpadDelta(10, 0, SensitivityPreset.MEDIUM, false, 16, 320, 1920).dx;
        double fast = TouchpadMath.computeTrackpadDelta(10, 0, SensitivityPreset.FAST, false, 16, 320, 1920).dx;
        double turbo = TouchpadMath.computeTrackpadDelta(10, 0, SensitivityPreset.TURBO, false, 16, 320, 1920).dx;
        assertTrue(slow < med && med < fast && fast < turbo);
    }

    @Test
    public void fasterFlickAcceleratesMoreThanSlowCrawl() {
        TouchpadMath.Delta crawl = TouchpadMath.computeTrackpadDelta(1, 0, SensitivityPreset.MEDIUM, false, 16, 320, 1920);
        TouchpadMath.Delta flick = TouchpadMath.computeTrackpadDelta(20, 0, SensitivityPreset.MEDIUM, false, 16, 320, 1920);
        assertTrue(flick.dx / 20.0 > crawl.dx * 1.5);
    }

    @Test
    public void scrollDirectionObeysNaturalAndFineScaling() {
        TouchpadMath.Delta nat = TouchpadMath.computeScrollDelta(0, 10, true, false, 1.8);
        TouchpadMath.Delta trad = TouchpadMath.computeScrollDelta(0, 10, false, false, 1.8);
        TouchpadMath.Delta fine = TouchpadMath.computeScrollDelta(0, 10, false, true, 1.8);
        assertEquals(-trad.dy, nat.dy, 1e-9);
        assertTrue(Math.abs(fine.dy) < Math.abs(trad.dy));
    }

    @Test
    public void splitRatioIsClamped() {
        assertEquals(0.24, TouchpadMath.clampSplitRatio(0.05), 1e-9);
        assertEquals(0.68, TouchpadMath.clampSplitRatio(0.95), 1e-9);
        assertEquals(0.42, TouchpadMath.clampSplitRatio(0.42), 1e-9);
        assertEquals(TouchpadMath.DEFAULT_SPLIT_RATIO, TouchpadMath.clampSplitRatio(Double.NaN), 1e-9);
    }

    @Test
    public void subpixelAccumulatorCarriesRemainders() {
        TouchpadMath.SubpixelAccumulator acc = new TouchpadMath.SubpixelAccumulator();
        TouchpadMath.IntDelta d1 = acc.push(0.4, -0.4);
        assertEquals(0, d1.dx);
        assertEquals(0, d1.dy);
        TouchpadMath.IntDelta d2 = acc.push(0.4, -0.4);
        assertEquals(0, d2.dx);
        assertEquals(0, d2.dy);
        TouchpadMath.IntDelta d3 = acc.push(0.4, -0.4);
        assertEquals(1, d3.dx);
        assertEquals(-1, d3.dy);
        assertEquals(0.2, acc.getRemainderX(), 1e-9);
        assertEquals(-0.2, acc.getRemainderY(), 1e-9);
    }
}
