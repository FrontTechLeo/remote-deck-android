package com.limelight.deck;

import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;

import org.junit.Test;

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
}
