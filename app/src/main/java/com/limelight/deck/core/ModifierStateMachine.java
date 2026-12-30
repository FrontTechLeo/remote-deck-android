package com.limelight.deck.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 3-state sticky modifier state machine: OFF -> ONESHOT -> LOCKED -> OFF.
 * Ported directly from paseo-remote-deck/client/modifier-state.ts.
 */
public final class ModifierStateMachine {

    public enum Mode {
        OFF,
        ONESHOT,
        LOCKED
    }

    public enum Modifier {
        CTRL("Ctrl", "⌃"),
        ALT("Alt", "⌥"),
        SHIFT("Shift", "⇧"),
        WIN("Win", "⌘");

        public final String pcLabel;
        public final String macLabel;

        Modifier(String pcLabel, String macLabel) {
            this.pcLabel = pcLabel;
            this.macLabel = macLabel;
        }
    }

    public static final Modifier[] ORDER = new Modifier[] {
            Modifier.CTRL,
            Modifier.ALT,
            Modifier.SHIFT,
            Modifier.WIN
    };

    private final EnumMap<Modifier, Mode> state = new EnumMap<>(Modifier.class);

    public ModifierStateMachine() {
        clearAll();
    }

    public Mode getMode(Modifier mod) {
        Mode m = state.get(mod);
        return m != null ? m : Mode.OFF;
    }

    /**
     * Advances a modifier on tap: OFF -> ONESHOT -> LOCKED -> OFF.
     */
    public Mode cycle(Modifier mod) {
        Mode current = getMode(mod);
        Mode next;
        switch (current) {
            case OFF:
                next = Mode.ONESHOT;
                break;
            case ONESHOT:
                next = Mode.LOCKED;
                break;
            default:
                next = Mode.OFF;
                break;
        }
        state.put(mod, next);
        return next;
    }

    /**
     * Forces a modifier directly to a mode (e.g. Shift selection lock button).
     */
    public boolean setMode(Modifier mod, Mode mode) {
        Mode safeMode = mode != null ? mode : Mode.OFF;
        if (getMode(mod) == safeMode) {
            return false;
        }
        state.put(mod, safeMode);
        return true;
    }

    /**
     * Returns all active modifiers (ONESHOT or LOCKED), merged with any extra modifiers without duplicates.
     */
    public List<Modifier> activeModifiers(Modifier... extra) {
        List<Modifier> result = new ArrayList<>();
        for (Modifier mod : ORDER) {
            if (getMode(mod) != Mode.OFF && !result.contains(mod)) {
                result.add(mod);
            }
        }
        if (extra != null) {
            for (Modifier mod : extra) {
                if (mod != null && !result.contains(mod)) {
                    result.add(mod);
                }
            }
        }
        return result;
    }

    /**
     * Returns modifiers currently in LOCKED state (physically held down on the host).
     */
    public List<Modifier> lockedModifiers() {
        List<Modifier> result = new ArrayList<>();
        for (Modifier mod : ORDER) {
            if (getMode(mod) == Mode.LOCKED) {
                result.add(mod);
            }
        }
        return result;
    }

    /**
     * Clears ONESHOT modifiers after a key or mouse click while preserving LOCKED modifiers.
     * @return true if any modifier changed state.
     */
    public boolean consumeOneShot() {
        boolean changed = false;
        for (Modifier mod : ORDER) {
            if (getMode(mod) == Mode.ONESHOT) {
                state.put(mod, Mode.OFF);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Clears all modifiers (used on releaseAll, pause, disconnect, or background).
     */
    public void clearAll() {
        for (Modifier mod : ORDER) {
            state.put(mod, Mode.OFF);
        }
    }

    public Map<Modifier, Mode> snapshot() {
        return Collections.unmodifiableMap(new EnumMap<>(state));
    }
}
