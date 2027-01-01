package com.limelight.deck.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Windows virtual key codes and modifier masks matching Moonlight/Artemis KeyboardTranslator,
 * plus grouped PC shortcut definitions and safe UTF-8 chunk splitting.
 * Pure Java — zero Android SDK dependency.
 */
public final class KeyMap {
    // Modifier bitmasks matching com.limelight.nvstream.input.KeyboardPacket
    public static final byte MOD_SHIFT = 0x01;
    public static final byte MOD_CTRL = 0x02;
    public static final byte MOD_ALT = 0x04;
    public static final byte MOD_META = 0x08;

    // Protocol key prefix matching KeyboardTranslator (0x80 << 8 | vk)
    public static final short KEY_PREFIX = (short) 0x80;

    // Mouse button codes matching MouseButtonPacket
    public static final byte MOUSE_LEFT = 0x01;
    public static final byte MOUSE_MIDDLE = 0x02;
    public static final byte MOUSE_RIGHT = 0x03;

    // Windows Virtual-Key (VK_*) codes
    public static final int VK_BACK = 0x08;
    public static final int VK_TAB = 0x09;
    public static final int VK_RETURN = 0x0D;
    public static final int VK_CAPITAL = 0x14;  // Caps Lock
    public static final int VK_ESCAPE = 0x1B;
    public static final int VK_SPACE = 0x20;
    public static final int VK_PRIOR = 0x21;  // Page Up
    public static final int VK_NEXT = 0x22;   // Page Down
    public static final int VK_END = 0x23;
    public static final int VK_HOME = 0x24;
    public static final int VK_LEFT = 0x25;
    public static final int VK_UP = 0x26;
    public static final int VK_RIGHT = 0x27;
    public static final int VK_DOWN = 0x28;
    public static final int VK_INSERT = 0x2D;
    public static final int VK_DELETE = 0x2E;

    public static final int VK_0 = 0x30;
    public static final int VK_1 = 0x31;
    public static final int VK_2 = 0x32;
    public static final int VK_3 = 0x33;
    public static final int VK_4 = 0x34;
    public static final int VK_5 = 0x35;
    public static final int VK_6 = 0x36;
    public static final int VK_7 = 0x37;
    public static final int VK_8 = 0x38;
    public static final int VK_9 = 0x39;

    public static final int VK_A = 0x41;
    public static final int VK_B = 0x42;
    public static final int VK_C = 0x43;
    public static final int VK_D = 0x44;
    public static final int VK_E = 0x45;
    public static final int VK_F = 0x46;
    public static final int VK_G = 0x47;
    public static final int VK_H = 0x48;
    public static final int VK_I = 0x49;
    public static final int VK_J = 0x4A;
    public static final int VK_K = 0x4B;
    public static final int VK_L = 0x4C;
    public static final int VK_M = 0x4D;
    public static final int VK_N = 0x4E;
    public static final int VK_O = 0x4F;
    public static final int VK_P = 0x50;
    public static final int VK_Q = 0x51;
    public static final int VK_R = 0x52;
    public static final int VK_S = 0x53;
    public static final int VK_T = 0x54;
    public static final int VK_U = 0x55;
    public static final int VK_V = 0x56;
    public static final int VK_W = 0x57;
    public static final int VK_X = 0x58;
    public static final int VK_Y = 0x59;
    public static final int VK_Z = 0x5A;

    public static final int VK_LWIN = 0x5B;
    public static final int VK_LSHIFT = 0xA0;
    public static final int VK_LCONTROL = 0xA2;
    public static final int VK_LMENU = 0xA4;

    public static final int VK_OEM_1 = 0xBA;      // ;:
    public static final int VK_OEM_PLUS = 0xBB;   // =+
    public static final int VK_OEM_COMMA = 0xBC;  // ,<
    public static final int VK_OEM_MINUS = 0xBD;  // -_
    public static final int VK_OEM_PERIOD = 0xBE; // .>
    public static final int VK_OEM_2 = 0xBF;      // /?
    public static final int VK_OEM_3 = 0xC0;      // `~
    public static final int VK_OEM_4 = 0xDB;      // [{
    public static final int VK_OEM_5 = 0xDC;      // \|
    public static final int VK_OEM_6 = 0xDD;      // ]}
    public static final int VK_OEM_7 = 0xDE;      // '"

    public static final int VK_F1 = 0x70;
    public static final int VK_F2 = 0x71;
    public static final int VK_F3 = 0x72;
    public static final int VK_F4 = 0x73;
    public static final int VK_F5 = 0x74;
    public static final int VK_F6 = 0x75;
    public static final int VK_F7 = 0x76;
    public static final int VK_F8 = 0x77;
    public static final int VK_F9 = 0x78;
    public static final int VK_F10 = 0x79;
    public static final int VK_F11 = 0x7A;
    public static final int VK_F12 = 0x7B;

    private KeyMap() {
    }

    public static short toProtocolKeyCode(int vkCode) {
        return (short) ((KEY_PREFIX << 8) | (vkCode & 0xFF));
    }

    /**
     * Maps an ASCII letter ('A'–'Z' or 'a'–'z') to its Windows VK_* code, or 0 if unsupported.
     */
    public static int letterToVk(char ch) {
        char upper = Character.toUpperCase(ch);
        if (upper >= 'A' && upper <= 'Z') {
            return VK_A + (upper - 'A');
        }
        return 0;
    }

    /**
     * Maps an ASCII digit ('0'–'9') to its Windows VK_* code, or 0 if unsupported.
     */
    public static int digitToVk(char ch) {
        if (ch >= '0' && ch <= '9') {
            return VK_0 + (ch - '0');
        }
        return 0;
    }

    public static int modifierToVk(ModifierStateMachine.Modifier mod) {
        switch (mod) {
            case CTRL:
                return VK_LCONTROL;
            case ALT:
                return VK_LMENU;
            case SHIFT:
                return VK_LSHIFT;
            case WIN:
                return VK_LWIN;
            default:
                return 0;
        }
    }

    public static byte modifierToMask(ModifierStateMachine.Modifier mod) {
        switch (mod) {
            case CTRL:
                return MOD_CTRL;
            case ALT:
                return MOD_ALT;
            case SHIFT:
                return MOD_SHIFT;
            case WIN:
                return MOD_META;
            default:
                return 0;
        }
    }

    public static byte modifiersToMask(List<ModifierStateMachine.Modifier> mods) {
        byte mask = 0;
        if (mods == null) {
            return mask;
        }
        for (ModifierStateMachine.Modifier mod : mods) {
            mask |= modifierToMask(mod);
        }
        return mask;
    }

    public static final class ShortcutDef {
        public final String label;
        public final int vkCode;
        public final ModifierStateMachine.Modifier[] modifiers;

        public ShortcutDef(String label, int vkCode, ModifierStateMachine.Modifier... modifiers) {
            this.label = label;
            this.vkCode = vkCode;
            this.modifiers = modifiers != null ? modifiers : new ModifierStateMachine.Modifier[0];
        }
    }

    public static final ShortcutDef[] WINDOWS_SYSTEM_SHORTCUTS = new ShortcutDef[] {
            new ShortcutDef("Alt+Tab", VK_TAB, ModifierStateMachine.Modifier.ALT),
            new ShortcutDef("Win+Tab", VK_TAB, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("Ctrl+Alt+Tab", VK_TAB, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT),
            new ShortcutDef("Shift+Tab", VK_TAB, ModifierStateMachine.Modifier.SHIFT),
            new ShortcutDef("Win", VK_LWIN),
            new ShortcutDef("桌面 Win+D", VK_D, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("剪贴历史 Win+V", VK_V, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("任务管理", VK_ESCAPE, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.SHIFT),
            new ShortcutDef("Alt+F4", VK_F4, ModifierStateMachine.Modifier.ALT),
            new ShortcutDef("Alt+Enter", VK_RETURN, ModifierStateMachine.Modifier.ALT),
            new ShortcutDef("◀桌面", VK_LEFT, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("桌面▶", VK_RIGHT, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("Win+Shift+←", VK_LEFT, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.SHIFT),
            new ShortcutDef("Ctrl+W", VK_W, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+T", VK_T, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+Shift+T", VK_T, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.SHIFT),
            new ShortcutDef("Ctrl+S", VK_S, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+F", VK_F, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+L", VK_L, ModifierStateMachine.Modifier.CTRL),
    };

    public static final ShortcutDef[] DISPLAY_STREAM_SHORTCUTS = new ShortcutDef[] {
            new ShortcutDef("Win+G", VK_G, ModifierStateMachine.Modifier.WIN),
            new ShortcutDef("HDR Win+Alt+B", VK_B, ModifierStateMachine.Modifier.WIN, ModifierStateMachine.Modifier.ALT),
            new ShortcutDef("切屏 Ctrl+Alt+Shift+F1", VK_F1, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT, ModifierStateMachine.Modifier.SHIFT),
            new ShortcutDef("切屏 Ctrl+Alt+Shift+F12", VK_F12, ModifierStateMachine.Modifier.CTRL, ModifierStateMachine.Modifier.ALT, ModifierStateMachine.Modifier.SHIFT),
    };

    public static final ShortcutDef[] NAV_EDIT_KEYS = new ShortcutDef[] {
            new ShortcutDef("Delete", VK_DELETE),
            new ShortcutDef("Insert", VK_INSERT),
            new ShortcutDef("Home", VK_HOME),
            new ShortcutDef("End", VK_END),
            new ShortcutDef("PgUp", VK_PRIOR),
            new ShortcutDef("PgDn", VK_NEXT),
            new ShortcutDef("Space", VK_SPACE),
            new ShortcutDef("←", VK_LEFT),
            new ShortcutDef("↑", VK_UP),
            new ShortcutDef("↓", VK_DOWN),
            new ShortcutDef("→", VK_RIGHT),
    };

    public static final ShortcutDef[] TERMINAL_SHORTCUTS = new ShortcutDef[] {
            new ShortcutDef("Ctrl+C 中断", VK_C, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+D", VK_D, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+R", VK_R, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+Z", VK_Z, ModifierStateMachine.Modifier.CTRL),
            new ShortcutDef("Ctrl+V", VK_V, ModifierStateMachine.Modifier.CTRL),
    };

    public static final ShortcutDef[] FUNCTION_KEYS = new ShortcutDef[] {
            new ShortcutDef("F1", VK_F1),
            new ShortcutDef("F2", VK_F2),
            new ShortcutDef("F3", VK_F3),
            new ShortcutDef("F4", VK_F4),
            new ShortcutDef("F5", VK_F5),
            new ShortcutDef("F6", VK_F6),
            new ShortcutDef("F7", VK_F7),
            new ShortcutDef("F8", VK_F8),
            new ShortcutDef("F9", VK_F9),
            new ShortcutDef("F10", VK_F10),
            new ShortcutDef("F11", VK_F11),
            new ShortcutDef("F12", VK_F12),
    };

    /**
     * Splits text safely on Unicode code-point boundaries so surrogate pairs (emoji, rare CJK)
     * are never torn apart when sending via LiSendUtf8TextEvent.
     */
    public static List<String> splitUtf8Chunks(String text, int maxCodeUnits) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        int limit = Math.max(2, maxCodeUnits);
        StringBuilder current = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            if (current.length() > 0 && current.length() + charCount > limit) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            current.appendCodePoint(cp);
            i += charCount;
        }
        if (current.length() > 0) {
            chunks.add(current.toString());
        }
        return chunks;
    }
}
