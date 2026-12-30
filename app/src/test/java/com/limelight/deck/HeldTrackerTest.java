package com.limelight.deck;

import com.limelight.deck.core.HeldTracker;
import com.limelight.deck.core.HeldTracker.HeldItem;
import com.limelight.deck.core.HeldTracker.Kind;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HeldTrackerTest {

    @Test
    public void tracksPressAndRelease() {
        HeldTracker tracker = new HeldTracker();
        assertTrue(tracker.isEmpty());
        tracker.markDown(Kind.MOUSE_BUTTON, 1);
        assertTrue(tracker.isHeld(Kind.MOUSE_BUTTON, 1));
        tracker.markUp(Kind.MOUSE_BUTTON, 1);
        assertFalse(tracker.isHeld(Kind.MOUSE_BUTTON, 1));
        assertTrue(tracker.isEmpty());
    }

    @Test
    public void filtersHeldReleasesOnly() {
        HeldTracker tracker = new HeldTracker();
        HeldItem leftBtn = new HeldItem(Kind.MOUSE_BUTTON, 1);
        HeldItem keyA = new HeldItem(Kind.KEY, 0x41);
        tracker.markDown(Kind.MOUSE_BUTTON, 1);

        List<HeldItem> allowed = tracker.filterHeldReleases(Arrays.asList(leftBtn, keyA));
        assertEquals(Collections.singletonList(leftBtn), allowed);
    }

    @Test
    public void drainsReverseWithModifiersLast() {
        HeldTracker tracker = new HeldTracker();
        tracker.markDown(Kind.MODIFIER, 0xA0); // Shift
        tracker.markDown(Kind.KEY, 0x41);      // A
        tracker.markDown(Kind.MOUSE_BUTTON, 1);// Left
        tracker.markDown(Kind.MODIFIER, 0xA2); // Ctrl

        List<HeldItem> drained = tracker.drainReverseForReleaseAll();
        assertEquals(4, drained.size());
        assertEquals(new HeldItem(Kind.MOUSE_BUTTON, 1), drained.get(0));
        assertEquals(new HeldItem(Kind.KEY, 0x41), drained.get(1));
        assertEquals(new HeldItem(Kind.MODIFIER, 0xA2), drained.get(2));
        assertEquals(new HeldItem(Kind.MODIFIER, 0xA0), drained.get(3));
        assertTrue(tracker.isEmpty());
    }
}
