package com.limelight.deck.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tracks mouse buttons, regular keys, and modifier keys currently held down on the host.
 * Guarantees reverse-order release on pause, background, mode switch, rotation, or disconnect,
 * preventing stuck keys or stuck drags.
 *
 * Ported and extended from paseo-remote-deck/server/held.ts.
 */
public final class HeldTracker {

    public enum Kind {
        MODIFIER,
        MOUSE_BUTTON,
        KEY
    }

    public static final class HeldItem {
        public final Kind kind;
        public final int code;

        public HeldItem(Kind kind, int code) {
            this.kind = kind;
            this.code = code;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HeldItem)) return false;
            HeldItem other = (HeldItem) o;
            return kind == other.kind && code == other.code;
        }

        @Override
        public int hashCode() {
            return 31 * kind.hashCode() + code;
        }

        @Override
        public String toString() {
            return kind.name() + ":" + code;
        }
    }

    private final Set<HeldItem> held = new LinkedHashSet<>();

    public synchronized void markDown(Kind kind, int code) {
        held.add(new HeldItem(kind, code));
    }

    public synchronized void markUp(Kind kind, int code) {
        held.remove(new HeldItem(kind, code));
    }

    public synchronized boolean isHeld(Kind kind, int code) {
        return held.contains(new HeldItem(kind, code));
    }

    public synchronized boolean isEmpty() {
        return held.isEmpty();
    }

    public synchronized List<HeldItem> heldItems() {
        return new ArrayList<>(held);
    }

    /**
     * Filters release candidates so only actually-held items are released while paused.
     */
    public synchronized List<HeldItem> filterHeldReleases(List<HeldItem> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }
        List<HeldItem> allowed = new ArrayList<>();
        for (HeldItem item : candidates) {
            if (held.contains(item)) {
                allowed.add(item);
            }
        }
        return allowed;
    }

    /**
     * Drains all held items in reverse press order (LIFO), prioritizing regular keys
     * and mouse buttons before modifiers so the host cleanly finishes any active combo.
     */
    public synchronized List<HeldItem> drainReverseForReleaseAll() {
        if (held.isEmpty()) {
            return Collections.emptyList();
        }
        List<HeldItem> all = new ArrayList<>(held);
        Collections.reverse(all);
        held.clear();

        List<HeldItem> nonModifiers = new ArrayList<>();
        List<HeldItem> modifiers = new ArrayList<>();
        for (HeldItem item : all) {
            if (item.kind == Kind.MODIFIER) {
                modifiers.add(item);
            } else {
                nonModifiers.add(item);
            }
        }
        nonModifiers.addAll(modifiers);
        return nonModifiers;
    }

    public synchronized void clear() {
        held.clear();
    }
}
