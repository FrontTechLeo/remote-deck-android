package com.limelight.deck.bridge;

/**
 * Immutable snapshot of the active streaming session pushed from ArtemisDeckAdapter to deck UI.
 */
public final class DeckSessionState {

    public enum ConnectionStatus {
        CONNECTING,
        STREAMING,
        RECONNECTING,
        DISCONNECTED
    }

    public enum CursorMode {
        REMOTE,
        LOCAL
    }

    public final ConnectionStatus status;
    public final String hostName;
    public final int videoWidth;
    public final int videoHeight;
    public final int fps;
    public final int rttMs;
    public final int decodeLatencyMs;
    public final CursorMode cursorMode;
    public final boolean hasExternalKeyboard;
    public final boolean hasExternalMouse;
    public final boolean virtualDisplayActive;
    public final boolean clipboardAvailable;
    public final String perfSummary;

    public DeckSessionState(
            ConnectionStatus status,
            String hostName,
            int videoWidth,
            int videoHeight,
            int fps,
            int rttMs,
            int decodeLatencyMs,
            CursorMode cursorMode,
            boolean hasExternalKeyboard,
            boolean hasExternalMouse,
            boolean virtualDisplayActive,
            boolean clipboardAvailable,
            String perfSummary
    ) {
        this.status = status != null ? status : ConnectionStatus.CONNECTING;
        this.hostName = hostName != null ? hostName : "PC";
        this.videoWidth = Math.max(0, videoWidth);
        this.videoHeight = Math.max(0, videoHeight);
        this.fps = Math.max(0, fps);
        this.rttMs = Math.max(0, rttMs);
        this.decodeLatencyMs = Math.max(0, decodeLatencyMs);
        this.cursorMode = cursorMode != null ? cursorMode : CursorMode.REMOTE;
        this.hasExternalKeyboard = hasExternalKeyboard;
        this.hasExternalMouse = hasExternalMouse;
        this.virtualDisplayActive = virtualDisplayActive;
        this.clipboardAvailable = clipboardAvailable;
        this.perfSummary = perfSummary != null ? perfSummary : "";
    }

    public static DeckSessionState initial(String hostName) {
        return new DeckSessionState(
                ConnectionStatus.CONNECTING,
                hostName,
                1920,
                1080,
                60,
                0,
                0,
                CursorMode.REMOTE,
                false,
                false,
                false,
                true,
                ""
        );
    }

    public DeckSessionState withStatus(ConnectionStatus newStatus) {
        return new DeckSessionState(
                newStatus, hostName, videoWidth, videoHeight, fps, rttMs, decodeLatencyMs,
                cursorMode, hasExternalKeyboard, hasExternalMouse, virtualDisplayActive,
                clipboardAvailable, perfSummary
        );
    }

    public DeckSessionState withMetrics(int newRttMs, int newDecodeMs, String newPerfSummary) {
        return new DeckSessionState(
                status, hostName, videoWidth, videoHeight, fps, newRttMs, newDecodeMs,
                cursorMode, hasExternalKeyboard, hasExternalMouse, virtualDisplayActive,
                clipboardAvailable, newPerfSummary != null ? newPerfSummary : perfSummary
        );
    }

    public DeckSessionState withCursorMode(CursorMode newCursorMode) {
        return new DeckSessionState(
                status, hostName, videoWidth, videoHeight, fps, rttMs, decodeLatencyMs,
                newCursorMode, hasExternalKeyboard, hasExternalMouse, virtualDisplayActive,
                clipboardAvailable, perfSummary
        );
    }

    public DeckSessionState withPeripherals(boolean extKeyboard, boolean extMouse) {
        return new DeckSessionState(
                status, hostName, videoWidth, videoHeight, fps, rttMs, decodeLatencyMs,
                cursorMode, extKeyboard, extMouse, virtualDisplayActive,
                clipboardAvailable, perfSummary
        );
    }
}
