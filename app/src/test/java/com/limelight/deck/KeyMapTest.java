package com.limelight.deck;

import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class KeyMapTest {

    @Test
    public void convertsVkToProtocolKeyCode() {
        assertEquals((short) ((0x80 << 8) | 0x1B), KeyMap.toProtocolKeyCode(KeyMap.VK_ESCAPE));
        assertEquals((short) ((0x80 << 8) | 0x7B), KeyMap.toProtocolKeyCode(KeyMap.VK_F12));
    }

    @Test
    public void combinesModifierMasks() {
        byte mask = KeyMap.modifiersToMask(Arrays.asList(
                ModifierStateMachine.Modifier.CTRL,
                ModifierStateMachine.Modifier.SHIFT
        ));
        assertEquals((byte) (KeyMap.MOD_CTRL | KeyMap.MOD_SHIFT), mask);
    }

    @Test
    public void mapsAllLettersAndDigitsToWindowsVkCodes() {
        for (char c = 'A'; c <= 'Z'; c++) {
            int expected = 0x41 + (c - 'A');
            assertEquals(expected, KeyMap.letterToVk(c));
            assertEquals(expected, KeyMap.letterToVk(Character.toLowerCase(c)));
        }
        assertEquals(0, KeyMap.letterToVk('1'));
        assertEquals(KeyMap.VK_Q, KeyMap.letterToVk('Q'));
        assertEquals(KeyMap.VK_M, KeyMap.letterToVk('m'));
        for (char d = '0'; d <= '9'; d++) {
            assertEquals(0x30 + (d - '0'), KeyMap.digitToVk(d));
        }
        assertEquals(0, KeyMap.digitToVk('A'));
        assertEquals(0x14, KeyMap.VK_CAPITAL);
        assertEquals(0xBA, KeyMap.VK_OEM_1);
        assertEquals(0xBB, KeyMap.VK_OEM_PLUS);
        assertEquals(0xBC, KeyMap.VK_OEM_COMMA);
        assertEquals(0xBD, KeyMap.VK_OEM_MINUS);
        assertEquals(0xBE, KeyMap.VK_OEM_PERIOD);
        assertEquals(0xBF, KeyMap.VK_OEM_2);
        assertEquals(0xC0, KeyMap.VK_OEM_3);
        assertEquals(0xDB, KeyMap.VK_OEM_4);
        assertEquals(0xDC, KeyMap.VK_OEM_5);
        assertEquals(0xDD, KeyMap.VK_OEM_6);
        assertEquals(0xDE, KeyMap.VK_OEM_7);
    }

    @Test
    public void splitUtf8ChunksPreservesSurrogatePairs() {
        String text = "你好😀世界🚀测试";
        List<String> chunks = KeyMap.splitUtf8Chunks(text, 3);
        StringBuilder rebuilt = new StringBuilder();
        for (String chunk : chunks) {
            assertTrue("Chunk must not exceed limit: " + chunk.length(), chunk.length() <= 3);
            // Ensure no lone surrogates
            for (int i = 0; i < chunk.length(); i++) {
                char c = chunk.charAt(i);
                if (Character.isHighSurrogate(c)) {
                    assertTrue(i + 1 < chunk.length() && Character.isLowSurrogate(chunk.charAt(i + 1)));
                    i++;
                } else {
                    assertTrue(!Character.isLowSurrogate(c));
                }
            }
            rebuilt.append(chunk);
        }
        assertEquals(text, rebuilt.toString());
    }

    @Test
    public void includesAllNativeSpecialKeysInKeyPanelGroups() {
        List<KeyMap.ShortcutDef> all = new ArrayList<>();
        all.addAll(Arrays.asList(KeyMap.WINDOWS_SYSTEM_SHORTCUTS));
        all.addAll(Arrays.asList(KeyMap.DISPLAY_STREAM_SHORTCUTS));
        all.addAll(Arrays.asList(KeyMap.NAV_EDIT_KEYS));
        all.addAll(Arrays.asList(KeyMap.TERMINAL_SHORTCUTS));
        all.addAll(Arrays.asList(KeyMap.FUNCTION_KEYS));

        assertHasShortcut(all, KeyMap.VK_F11);
        assertHasShortcut(all, KeyMap.VK_F4, ModifierStateMachine.Modifier.ALT);
        assertHasShortcut(all, KeyMap.VK_RETURN, ModifierStateMachine.Modifier.ALT);
        assertHasShortcut(all, KeyMap.VK_V, ModifierStateMachine.Modifier.CTRL);
        assertHasShortcut(all, KeyMap.VK_LWIN);
        assertHasShortcut(all, KeyMap.VK_D, ModifierStateMachine.Modifier.WIN);
        assertHasShortcut(all, KeyMap.VK_G, ModifierStateMachine.Modifier.WIN);
        assertHasShortcut(all, KeyMap.VK_TAB, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT);
        assertHasShortcut(all, KeyMap.VK_TAB, ModifierStateMachine.Modifier.SHIFT);
        assertHasShortcut(all, KeyMap.VK_LEFT, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.SHIFT);
        assertHasShortcut(all, KeyMap.VK_F1,
                ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT, ModifierStateMachine.Modifier.SHIFT);
        assertHasShortcut(all, KeyMap.VK_F12,
                ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT, ModifierStateMachine.Modifier.SHIFT);
        assertHasShortcut(all, KeyMap.VK_B, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.ALT);

        // Verify Win+Shift+Left and HDR live in the intended sections
        assertHasShortcut(Arrays.asList(KeyMap.WINDOWS_SYSTEM_SHORTCUTS),
                KeyMap.VK_LEFT, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.SHIFT);
        assertHasShortcut(Arrays.asList(KeyMap.DISPLAY_STREAM_SHORTCUTS),
                KeyMap.VK_B, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.ALT);
        assertHasShortcut(Arrays.asList(KeyMap.TERMINAL_SHORTCUTS),
                KeyMap.VK_V, ModifierStateMachine.Modifier.CTRL);
    }

    private static void assertHasShortcut(
            List<KeyMap.ShortcutDef> defs,
            int expectedVk,
            ModifierStateMachine.Modifier... expectedMods
    ) {
        List<ModifierStateMachine.Modifier> expectedModList = Arrays.asList(expectedMods);
        for (KeyMap.ShortcutDef def : defs) {
            if (def.vkCode == expectedVk && Arrays.equals(def.modifiers, expectedMods)) {
                return;
            }
        }
        throw new AssertionError("Missing shortcut vk=0x" + Integer.toHexString(expectedVk) + " mods=" + expectedModList);
    }
}
