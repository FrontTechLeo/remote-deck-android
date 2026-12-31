package com.limelight.deck;

import com.limelight.deck.core.FloatingBoundsMath;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FloatingBoundsMathTest {
    @Test
    public void computesSafeBoundsRespectingImeBottomInset() {
        FloatingBoundsMath.Bounds b = FloatingBoundsMath.computeSafeBounds(1080, 2400, 360, 300, 12, 800);
        assertEquals(12f, b.minX, 1e-4f);
        assertEquals(708f, b.maxX, 1e-4f);
        assertEquals(12f, b.minY, 1e-4f);
        assertEquals(1288f, b.maxY, 1e-4f);
    }

    @Test
    public void collapsesBoundsWhenViewLargerThanAvailableSpace() {
        FloatingBoundsMath.Bounds b = FloatingBoundsMath.computeSafeBounds(300, 200, 400, 260, 10, 0);
        assertEquals(10f, b.minX, 1e-4f);
        assertEquals(10f, b.maxX, 1e-4f);
        assertEquals(10f, b.minY, 1e-4f);
        assertEquals(10f, b.maxY, 1e-4f);
    }

    @Test
    public void fractionAndPositionRoundTripSafely() {
        float pos = FloatingBoundsMath.fractionToPosition(0.75f, 20f, 420f);
        assertEquals(320f, pos, 1e-4f);
        assertEquals(0.75f, FloatingBoundsMath.positionToFraction(pos, 20f, 420f), 1e-4f);
        assertEquals(0f, FloatingBoundsMath.positionToFraction(100f, 20f, 20f), 1e-4f);
        assertEquals(420f, FloatingBoundsMath.fractionToPosition(Float.NaN, 20f, 420f), 1e-4f);
    }

    @Test
    public void exceedsSlopUsesEuclideanDistance() {
        assertFalse(FloatingBoundsMath.exceedsSlop(3f, 4f, 6f));
        assertTrue(FloatingBoundsMath.exceedsSlop(5f, 5f, 6f));
    }
}
