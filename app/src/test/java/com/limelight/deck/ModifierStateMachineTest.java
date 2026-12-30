package com.limelight.deck;

import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.ModifierStateMachine.Mode;
import com.limelight.deck.core.ModifierStateMachine.Modifier;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ModifierStateMachineTest {

    @Test
    public void cyclesOffOneshotLockedOff() {
        ModifierStateMachine sm = new ModifierStateMachine();
        assertEquals(Collections.emptyList(), sm.activeModifiers());
        assertEquals(Collections.emptyList(), sm.lockedModifiers());

        assertEquals(Mode.ONESHOT, sm.cycle(Modifier.CTRL));
        assertEquals(Collections.singletonList(Modifier.CTRL), sm.activeModifiers());
        assertEquals(Collections.emptyList(), sm.lockedModifiers());

        assertEquals(Mode.LOCKED, sm.cycle(Modifier.CTRL));
        assertEquals(Collections.singletonList(Modifier.CTRL), sm.lockedModifiers());

        assertEquals(Mode.OFF, sm.cycle(Modifier.CTRL));
        assertEquals(Collections.emptyList(), sm.activeModifiers());
    }

    @Test
    public void consumeOneShotReleasesOneshotButKeepsLocked() {
        ModifierStateMachine sm = new ModifierStateMachine();
        sm.cycle(Modifier.CTRL); // oneshot
        sm.setMode(Modifier.SHIFT, Mode.LOCKED);

        assertEquals(Arrays.asList(Modifier.CTRL, Modifier.SHIFT), sm.activeModifiers());
        assertTrue(sm.consumeOneShot());
        assertEquals(Mode.OFF, sm.getMode(Modifier.CTRL));
        assertEquals(Mode.LOCKED, sm.getMode(Modifier.SHIFT));
        assertFalse(sm.consumeOneShot());
    }

    @Test
    public void extraModifiersMergeWithoutDuplicates() {
        ModifierStateMachine sm = new ModifierStateMachine();
        sm.setMode(Modifier.SHIFT, Mode.LOCKED);
        assertEquals(Arrays.asList(Modifier.SHIFT, Modifier.ALT), sm.activeModifiers(Modifier.SHIFT, Modifier.ALT));
    }

    @Test
    public void clearAllResetsEverything() {
        ModifierStateMachine sm = new ModifierStateMachine();
        sm.setMode(Modifier.WIN, Mode.LOCKED);
        sm.setMode(Modifier.ALT, Mode.ONESHOT);
        sm.clearAll();
        assertEquals(Collections.emptyList(), sm.activeModifiers());
        assertEquals(Collections.emptyList(), sm.lockedModifiers());
    }
}
