package com.limelight.deck.input;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.core.HeldTracker;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.SensitivityPreset;
import com.limelight.deck.core.TouchpadMath;

import java.util.ArrayList;
import java.util.List;

/**
 * Coordinates sticky modifiers, drag lock, precision mode, held-state tracking, and subpixel
 * accumulation above DeckSessionBridge.
 * Pure Java — zero Android SDK dependency so all gesture/combo flows are JVM unit-testable.
 */
public final class DeckInputDispatcher {

    public interface StateListener {
        void onStateChanged();
    }

    private final DeckSessionBridge bridge;
    private final ModifierStateMachine modifiers = new ModifierStateMachine();
    private final HeldTracker heldTracker = new HeldTracker();
    private final TouchpadMath.SubpixelAccumulator moveAccumulator = new TouchpadMath.SubpixelAccumulator();
    private final TouchpadMath.SubpixelAccumulator scrollAccumulator = new TouchpadMath.SubpixelAccumulator();

    private boolean dragLocked = false;
    private boolean precision = false;
    private boolean naturalScroll = true;
    private boolean paused = false;
    private SensitivityPreset sensitivity = SensitivityPreset.MEDIUM;
    private StateListener listener;

    public DeckInputDispatcher(DeckSessionBridge bridge) {
        this.bridge = bridge;
    }

    public void setStateListener(StateListener listener) {
        this.listener = listener;
    }

    public ModifierStateMachine getModifiers() {
        return modifiers;
    }

    public HeldTracker getHeldTracker() {
        return heldTracker;
    }

    public boolean isDragLocked() {
        return dragLocked;
    }

    public boolean isPrecision() {
        return precision;
    }

    public boolean isNaturalScroll() {
        return naturalScroll;
    }

    public SensitivityPreset getSensitivity() {
        return sensitivity;
    }

    public void setSensitivity(SensitivityPreset sensitivity) {
        if (sensitivity != null && this.sensitivity != sensitivity) {
            this.sensitivity = sensitivity;
            notifyChanged();
        }
    }

    public void setPrecision(boolean precision) {
        if (this.precision != precision) {
            this.precision = precision;
            moveAccumulator.reset();
            notifyChanged();
        }
    }

    public void togglePrecision() {
        setPrecision(!precision);
    }

    public void setNaturalScroll(boolean naturalScroll) {
        if (this.naturalScroll != naturalScroll) {
            this.naturalScroll = naturalScroll;
            scrollAccumulator.reset();
            notifyChanged();
        }
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        if (paused) {
            releaseAll();
        }
    }

    /**
     * Cycles a sticky modifier: OFF -> ONESHOT -> LOCKED -> OFF.
     * Physically holds/releases the modifier key on the host only for LOCKED state.
     */
    public void cycleModifier(ModifierStateMachine.Modifier mod) {
        ModifierStateMachine.Mode prev = modifiers.getMode(mod);
        ModifierStateMachine.Mode next = modifiers.cycle(mod);
        syncModifierHoldTransition(mod, prev, next);
        notifyChanged();
    }

    /**
     * Toggles Shift directly between OFF and LOCKED for rapid multi-step text selection.
     */
    public void toggleShiftLock() {
        ModifierStateMachine.Mode prev = modifiers.getMode(ModifierStateMachine.Modifier.SHIFT);
        ModifierStateMachine.Mode next = (prev == ModifierStateMachine.Mode.LOCKED)
                ? ModifierStateMachine.Mode.OFF
                : ModifierStateMachine.Mode.LOCKED;
        modifiers.setMode(ModifierStateMachine.Modifier.SHIFT, next);
        syncModifierHoldTransition(ModifierStateMachine.Modifier.SHIFT, prev, next);
        notifyChanged();
    }

    private void syncModifierHoldTransition(
            ModifierStateMachine.Modifier mod,
            ModifierStateMachine.Mode prev,
            ModifierStateMachine.Mode next
    ) {
        if (paused) {
            return;
        }
        int vk = KeyMap.modifierToVk(mod);
        short keyCode = KeyMap.toProtocolKeyCode(vk);
        if (prev != ModifierStateMachine.Mode.LOCKED && next == ModifierStateMachine.Mode.LOCKED) {
            byte mask = KeyMap.modifiersToMask(modifiers.lockedModifiers());
            heldTracker.markDown(HeldTracker.Kind.MODIFIER, vk);
            bridge.keyEvent(keyCode, true, mask);
        } else if (prev == ModifierStateMachine.Mode.LOCKED && next != ModifierStateMachine.Mode.LOCKED) {
            byte mask = KeyMap.modifiersToMask(modifiers.lockedModifiers());
            heldTracker.markUp(HeldTracker.Kind.MODIFIER, vk);
            bridge.keyEvent(keyCode, false, mask);
        }
    }

    /**
     * Converts raw trackpad dp displacement into host relative movement using TouchpadMath
     * and subpixel remainder accumulation.
     */
    public void moveTrackpad(double rawDxDp, double rawDyDp, double dtMs, double padWidthDp, double displayWidthPx) {
        if (paused) {
            return;
        }
        TouchpadMath.Delta scaled = TouchpadMath.computeTrackpadDelta(
                rawDxDp, rawDyDp, sensitivity, precision, dtMs, padWidthDp, displayWidthPx);
        TouchpadMath.IntDelta ints = moveAccumulator.push(scaled.dx, scaled.dy);
        if (ints.dx != 0 || ints.dy != 0) {
            bridge.moveRelative(ints.dx, ints.dy);
        }
    }

    /** Sends an exact integer pixel nudge (e.g. from SelectionPanel nudge buttons). */
    public void nudge(int dx, int dy) {
        if (paused || (dx == 0 && dy == 0)) {
            return;
        }
        bridge.moveRelative(dx, dy);
    }

    public void moveAbsolute(float nx, float ny) {
        if (paused) {
            return;
        }
        bridge.moveAbsolute(nx, ny);
    }

    /**
     * Converts raw scroll drag (in dp) into high-resolution protocol scroll deltas
     * (WHEEL_DELTA = 120 per classic notch) with subpixel accumulation.
     */
    public void scrollTrackpad(double rawDxDp, double rawDyDp, boolean fine) {
        if (paused) {
            return;
        }
        // Scale touch dp into Windows high-res WHEEL_DELTA units (~3.0 units per dp feels smooth & natural)
        TouchpadMath.Delta delta = TouchpadMath.computeScrollDelta(rawDxDp, rawDyDp, naturalScroll, fine, 3.0);
        TouchpadMath.IntDelta ints = scrollAccumulator.push(delta.dx, delta.dy);
        if (ints.dx != 0 || ints.dy != 0) {
            // In Windows MOUSEEVENTF_WHEEL, positive dy scrolls UP; drag down (+dy) with traditional scrolls up.
            bridge.scrollHighRes(ints.dx, ints.dy);
        }
    }

    /**
     * Direct high-res scroll nudge (e.g. from dedicated edge scroll strips).
     */
    public void scrollStrip(double rawDxDp, double rawDyDp) {
        if (paused) {
            return;
        }
        double dir = naturalScroll ? -1.0 : 1.0;
        TouchpadMath.IntDelta ints = scrollAccumulator.push(rawDxDp * dir * 4.2, rawDyDp * dir * 4.2);
        if (ints.dx != 0 || ints.dy != 0) {
            bridge.scrollHighRes(ints.dx, ints.dy);
        }
    }

    public void setMouseButton(DeckSessionBridge.MouseButton button, boolean down) {
        if (button == null) {
            return;
        }
        if (paused && down) {
            return;
        }
        if (down) {
            heldTracker.markDown(HeldTracker.Kind.MOUSE_BUTTON, button.protocolCode);
            bridge.mouseButton(button, true);
        } else {
            if (paused && !heldTracker.isHeld(HeldTracker.Kind.MOUSE_BUTTON, button.protocolCode)) {
                return;
            }
            heldTracker.markUp(HeldTracker.Kind.MOUSE_BUTTON, button.protocolCode);
            bridge.mouseButton(button, false);
        }
    }

    public void clickMouse(DeckSessionBridge.MouseButton button, int count) {
        if (paused || button == null || count <= 0) {
            return;
        }
        List<ModifierStateMachine.Modifier> tempMods = pressTempModifiers();
        byte mask = currentEffectiveMask(tempMods);
        for (int i = 0; i < count; i++) {
            setMouseButton(button, true);
            setMouseButton(button, false);
        }
        releaseTempModifiers(tempMods, mask);
        if (modifiers.consumeOneShot()) {
            notifyChanged();
        }
    }

    public void setDragLock(boolean locked) {
        if (this.dragLocked == locked) {
            return;
        }
        this.dragLocked = locked;
        setMouseButton(DeckSessionBridge.MouseButton.LEFT, locked);
        notifyChanged();
    }

    public void toggleDragLock() {
        setDragLock(!dragLocked);
    }

    /**
     * Presses and releases a single virtual key with all active sticky modifiers + extra shortcut modifiers.
     */
    public void tapKey(int vkCode, ModifierStateMachine.Modifier... extra) {
        if (paused || vkCode == 0) {
            return;
        }
        List<ModifierStateMachine.Modifier> tempMods = pressTempModifiers(extra);
        byte mask = currentEffectiveMask(tempMods);
        short proto = KeyMap.toProtocolKeyCode(vkCode);
        bridge.keyEvent(proto, true, mask);
        bridge.keyEvent(proto, false, mask);
        releaseTempModifiers(tempMods, mask);
        if (modifiers.consumeOneShot()) {
            notifyChanged();
        }
    }

    /**
     * Sends key-down or key-up for repeat-capable keys (arrows, backspace) preserving LOCKED modifiers.
     */
    public void sendKeyHoldEvent(int vkCode, boolean down, ModifierStateMachine.Modifier... extra) {
        if (vkCode == 0) {
            return;
        }
        if (paused && down) {
            return;
        }
        short proto = KeyMap.toProtocolKeyCode(vkCode);
        if (down) {
            List<ModifierStateMachine.Modifier> tempMods = pressTempModifiers(extra);
            byte mask = currentEffectiveMask(tempMods);
            heldTracker.markDown(HeldTracker.Kind.KEY, vkCode);
            bridge.keyEvent(proto, true, mask);
            releaseTempModifiers(tempMods, mask);
            if (modifiers.consumeOneShot()) {
                notifyChanged();
            }
        } else {
            byte mask = KeyMap.modifiersToMask(modifiers.lockedModifiers());
            heldTracker.markUp(HeldTracker.Kind.KEY, vkCode);
            bridge.keyEvent(proto, false, mask);
        }
    }

    public void consumeOneShotOnly() {
        if (modifiers.consumeOneShot()) {
            notifyChanged();
        }
    }

    /**
     * Sends text via UTF-8 direct injection or Apollo clipboard paste, optionally appending Enter.
     */
    public void sendText(String text, boolean pasteMode, boolean restoreClipboard, boolean appendEnter) {
        if (paused) {
            return;
        }
        if (text != null && !text.isEmpty()) {
            if (pasteMode) {
                bridge.pasteText(text, restoreClipboard);
            } else {
                bridge.typeUtf8(text);
            }
        }
        if (appendEnter) {
            tapKey(KeyMap.VK_RETURN);
        }
    }

    /**
     * Releases EVERY held key, mouse button (including drag lock), and locked modifier in LIFO order.
     */
    public void releaseAll() {
        List<HeldTracker.HeldItem> items = heldTracker.drainReverseForReleaseAll();
        for (HeldTracker.HeldItem item : items) {
            switch (item.kind) {
                case KEY:
                    bridge.keyEvent(KeyMap.toProtocolKeyCode(item.code), false, (byte) 0);
                    break;
                case MOUSE_BUTTON:
                    if (item.code == DeckSessionBridge.MouseButton.LEFT.protocolCode) {
                        bridge.mouseButton(DeckSessionBridge.MouseButton.LEFT, false);
                    } else if (item.code == DeckSessionBridge.MouseButton.MIDDLE.protocolCode) {
                        bridge.mouseButton(DeckSessionBridge.MouseButton.MIDDLE, false);
                    } else if (item.code == DeckSessionBridge.MouseButton.RIGHT.protocolCode) {
                        bridge.mouseButton(DeckSessionBridge.MouseButton.RIGHT, false);
                    }
                    break;
                case MODIFIER:
                    bridge.keyEvent(KeyMap.toProtocolKeyCode(item.code), false, (byte) 0);
                    break;
            }
        }
        modifiers.clearAll();
        dragLocked = false;
        moveAccumulator.reset();
        scrollAccumulator.reset();
        notifyChanged();
    }

    /**
     * Resets all local state cleanly after reconnect without leaving stale lock badges.
     */
    public void resetAfterReconnect() {
        heldTracker.clear();
        modifiers.clearAll();
        dragLocked = false;
        moveAccumulator.reset();
        scrollAccumulator.reset();
        notifyChanged();
    }

    private List<ModifierStateMachine.Modifier> pressTempModifiers(ModifierStateMachine.Modifier... extra) {
        List<ModifierStateMachine.Modifier> locked = modifiers.lockedModifiers();
        List<ModifierStateMachine.Modifier> needed = modifiers.activeModifiers(extra);
        List<ModifierStateMachine.Modifier> temp = new ArrayList<>();
        byte mask = KeyMap.modifiersToMask(locked);
        for (ModifierStateMachine.Modifier mod : needed) {
            if (!locked.contains(mod)) {
                int vk = KeyMap.modifierToVk(mod);
                temp.add(mod);
                bridge.keyEvent(KeyMap.toProtocolKeyCode(vk), true, mask);
                mask |= KeyMap.modifierToMask(mod);
            }
        }
        return temp;
    }

    private void releaseTempModifiers(List<ModifierStateMachine.Modifier> temp, byte initialMask) {
        byte mask = initialMask;
        for (int i = temp.size() - 1; i >= 0; i--) {
            ModifierStateMachine.Modifier mod = temp.get(i);
            int vk = KeyMap.modifierToVk(mod);
            mask &= (byte) ~KeyMap.modifierToMask(mod);
            bridge.keyEvent(KeyMap.toProtocolKeyCode(vk), false, mask);
        }
    }

    private byte currentEffectiveMask(List<ModifierStateMachine.Modifier> tempMods) {
        byte mask = KeyMap.modifiersToMask(modifiers.lockedModifiers());
        for (ModifierStateMachine.Modifier mod : tempMods) {
            mask |= KeyMap.modifierToMask(mod);
        }
        return mask;
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onStateChanged();
        }
    }
}
