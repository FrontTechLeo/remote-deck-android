package com.limelight.deck;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.input.DeckInputDispatcher;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DeckInputDispatcherTest {

    private static final class FakeBridge implements DeckSessionBridge {
        final List<String> events = new ArrayList<>();
        DeckSessionState state = DeckSessionState.initial("TestPC");

        @Override
        public void moveRelative(int dx, int dy) {
            events.add("move:" + dx + "," + dy);
        }

        @Override
        public void moveAbsolute(float nx, float ny) {
            events.add("abs:" + nx + "," + ny);
        }

        @Override
        public void mouseButton(MouseButton button, boolean down) {
            events.add("btn:" + button.name() + ":" + (down ? "down" : "up"));
        }

        @Override
        public void scrollHighRes(int dx, int dy) {
            events.add("scroll:" + dx + "," + dy);
        }

        @Override
        public void keyEvent(short protocolKeyCode, boolean down, byte modifierMask) {
            events.add("key:" + (protocolKeyCode & 0xFF) + ":" + (down ? "down" : "up") + ":m" + modifierMask);
        }

        @Override
        public void typeUtf8(String text) {
            events.add("utf8:" + text);
        }

        @Override
        public void pasteText(String text, boolean restoreClipboard) {
            events.add("paste:" + text + ":restore=" + restoreClipboard);
        }

        @Override
        public void syncClipboardFromHost() {
            events.add("clip:pull");
        }

        @Override
        public void syncClipboardToHost() {
            events.add("clip:push");
        }

        @Override
        public void updateViewport(float scale, float panX, float panY) {
            events.add("vp:" + scale);
        }

        @Override
        public void setCursorMode(DeckSessionState.CursorMode mode) {
            state = state.withCursorMode(mode);
        }

        @Override
        public DeckSessionState getState() {
            return state;
        }

        @Override
        public void openHostMenu() {
            events.add("menu");
        }

        @Override
        public void exitDeckMode() {
            events.add("exit");
        }

        @Override
        public void disconnect() {
            events.add("disconnect");
        }

        @Override
        public void showMessage(String message) {
            events.add("msg:" + message);
        }
    }

    @Test
    public void oneShotModifierConsumedOnNextKey() {
        FakeBridge bridge = new FakeBridge();
        DeckInputDispatcher d = new DeckInputDispatcher(bridge);

        d.cycleModifier(ModifierStateMachine.Modifier.CTRL);
        assertEquals(ModifierStateMachine.Mode.ONESHOT, d.getModifiers().getMode(ModifierStateMachine.Modifier.CTRL));

        d.tapKey(KeyMap.VK_C);
        assertEquals(ModifierStateMachine.Mode.OFF, d.getModifiers().getMode(ModifierStateMachine.Modifier.CTRL));
        assertTrue(bridge.events.contains("key:" + KeyMap.VK_LCONTROL + ":down:m0"));
        assertTrue(bridge.events.contains("key:" + KeyMap.VK_C + ":down:m" + KeyMap.MOD_CTRL));
        assertTrue(bridge.events.contains("key:" + KeyMap.VK_C + ":up:m" + KeyMap.MOD_CTRL));
        assertTrue(bridge.events.contains("key:" + KeyMap.VK_LCONTROL + ":up:m0"));
    }

    @Test
    public void lockedShiftAndDragLockReleaseOnReleaseAll() {
        FakeBridge bridge = new FakeBridge();
        DeckInputDispatcher d = new DeckInputDispatcher(bridge);

        d.toggleShiftLock();
        d.toggleDragLock();
        assertTrue(d.isDragLocked());
        assertEquals(ModifierStateMachine.Mode.LOCKED, d.getModifiers().getMode(ModifierStateMachine.Modifier.SHIFT));

        d.tapKey(KeyMap.VK_RIGHT);
        // Shift remains locked after arrow tap
        assertEquals(ModifierStateMachine.Mode.LOCKED, d.getModifiers().getMode(ModifierStateMachine.Modifier.SHIFT));

        bridge.events.clear();
        d.releaseAll();
        assertFalse(d.isDragLocked());
        assertEquals(ModifierStateMachine.Mode.OFF, d.getModifiers().getMode(ModifierStateMachine.Modifier.SHIFT));
        assertEquals("btn:LEFT:up", bridge.events.get(0));
        assertEquals("key:" + KeyMap.VK_LSHIFT + ":up:m0", bridge.events.get(1));
    }

    @Test
    public void pausedStateDropsNewPressesAndReleasesHeld() {
        FakeBridge bridge = new FakeBridge();
        DeckInputDispatcher d = new DeckInputDispatcher(bridge);

        d.toggleDragLock();
        bridge.events.clear();

        d.setPaused(true);
        assertEquals(1, bridge.events.size());
        assertEquals("btn:LEFT:up", bridge.events.get(0));

        bridge.events.clear();
        d.tapKey(KeyMap.VK_A);
        d.moveTrackpad(20, 20, 16, 320, 1920);
        assertTrue(bridge.events.isEmpty());
    }

    @Test
    public void sendTextSupportsUtf8AndPasteWithEnter() {
        FakeBridge bridge = new FakeBridge();
        DeckInputDispatcher d = new DeckInputDispatcher(bridge);

        d.sendText("你好", false, true, true);
        assertEquals("utf8:你好", bridge.events.get(0));
        assertEquals("key:" + KeyMap.VK_RETURN + ":down:m0", bridge.events.get(1));

        bridge.events.clear();
        d.sendText("多行文本", true, true, false);
        assertEquals("paste:多行文本:restore=true", bridge.events.get(0));
    }
}
