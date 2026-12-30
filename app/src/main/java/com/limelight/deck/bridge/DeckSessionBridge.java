package com.limelight.deck.bridge;

/**
 * Decoupling contract between deck/ (core, input, ui) and Artemis internals (Game, NvConnection, JNI).
 * Pure Java — zero Android SDK dependency so deck/input can be unit-tested with an in-memory fake.
 */
public interface DeckSessionBridge {

    enum MouseButton {
        LEFT((byte) 0x01),
        MIDDLE((byte) 0x02),
        RIGHT((byte) 0x03);

        public final byte protocolCode;

        MouseButton(byte protocolCode) {
            this.protocolCode = protocolCode;
        }
    }

    /** Sends an integer relative pointer displacement over ENet/UDP. */
    void moveRelative(int dx, int dy);

    /** Sends a normalized 0..1 absolute pointer position. */
    void moveAbsolute(float nx, float ny);

    /** Sends a mouse button press or release. */
    void mouseButton(MouseButton button, boolean down);

    /**
     * Sends high-resolution smooth scroll amounts (WHEEL_DELTA = 120 per classic notch).
     * Positive dy scrolls up (wheel away from user) or down depending on host convention.
     */
    void scrollHighRes(int dx, int dy);

    /**
     * Sends a keyboard event using Moonlight protocol keyCode ((0x80 << 8) | VK_*) and modifier bitmask.
     */
    void keyEvent(short protocolKeyCode, boolean down, byte modifierMask);

    /** Sends a UTF-8 text chunk directly via LiSendUtf8TextEvent (does not touch host clipboard). */
    void typeUtf8(String text);

    /** Syncs text to host Apollo clipboard and optionally triggers Ctrl+V. */
    void pasteText(String text, boolean restoreClipboard);

    /** Triggers host-to-device clipboard pull (Apollo extension). */
    void syncClipboardFromHost();

    /** Triggers device-to-host clipboard push (Apollo extension). */
    void syncClipboardToHost();

    /** Updates local GPU zoom/pan on the stream viewport container (1x..4x). */
    void updateViewport(float scale, float panX, float panY);

    /** Switches between embedded remote cursor and Artemis local cursor overlay. */
    void setCursorMode(DeckSessionState.CursorMode mode);

    /** Returns the current immutable session snapshot. */
    DeckSessionState getState();

    /** Opens Artemis's built-in settings / mouse mode dialog or server commands menu. */
    void openHostMenu();

    /** Requests switching back to classic Artemis fullscreen layout. */
    void exitDeckMode();

    /** Gracefully disconnects from the streaming session. */
    void disconnect();

    /** Displays a brief non-blocking status toast/hint. */
    void showMessage(String message);
}
