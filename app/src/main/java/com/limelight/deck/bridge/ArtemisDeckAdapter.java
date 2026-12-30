package com.limelight.deck.bridge;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.widget.Toast;

import com.limelight.Game;
import com.limelight.LimeLog;
import com.limelight.deck.core.KeyMap;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.jni.MoonBridge;

import java.util.List;

/**
 * Thin adapter — the ONLY class in deck/ that talks directly to Artemis Game, NvConnection,
 * MoonBridge, and Apollo HTTP clipboard endpoints.
 */
public final class ArtemisDeckAdapter implements DeckSessionBridge {
    private static final int REFERENCE_ABS_WIDTH = 32767;
    private static final int REFERENCE_ABS_HEIGHT = 32767;
    private static final int UTF8_CHUNK_SIZE = 512;

    private final Game game;
    private final ClipboardManager clipboardManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ViewportListener viewportListener;
    private final ModeListener modeListener;

    private volatile DeckSessionState state;

    public interface ViewportListener {
        void onViewportChanged(float scale, float panX, float panY);
    }

    public interface ModeListener {
        void onCursorModeRequested(DeckSessionState.CursorMode mode);
        void onExitDeckRequested();
    }

    public ArtemisDeckAdapter(
            Game game,
            String hostName,
            int videoWidth,
            int videoHeight,
            int fps,
            boolean virtualDisplayActive,
            boolean initialLocalCursor,
            ViewportListener viewportListener,
            ModeListener modeListener
    ) {
        this.game = game;
        this.clipboardManager = (ClipboardManager) game.getSystemService(Context.CLIPBOARD_SERVICE);
        this.viewportListener = viewportListener;
        this.modeListener = modeListener;
        this.state = new DeckSessionState(
                DeckSessionState.ConnectionStatus.CONNECTING,
                hostName,
                videoWidth,
                videoHeight,
                fps,
                0,
                0,
                initialLocalCursor ? DeckSessionState.CursorMode.LOCAL : DeckSessionState.CursorMode.REMOTE,
                false,
                false,
                virtualDisplayActive,
                true,
                ""
        );
    }

    public void updateState(DeckSessionState newState) {
        if (newState != null) {
            this.state = newState;
        }
    }

    public void refreshMetricsFromRuntime(int decodeLatencyMs, String perfSummary) {
        int rttMs = 0;
        try {
            long rttInfo = MoonBridge.getEstimatedRttInfo();
            if (rttInfo > 0) {
                rttMs = (int) (rttInfo >> 32);
            }
        } catch (Throwable ignored) {
            // Native library may not be ready during early lifecycle or unit tests
        }
        this.state = this.state.withMetrics(Math.max(0, rttMs), Math.max(0, decodeLatencyMs), perfSummary);
    }

    private NvConnection activeConn() {
        return game.conn;
    }

    private static short clampShort(int value) {
        if (value > Short.MAX_VALUE) return Short.MAX_VALUE;
        if (value < Short.MIN_VALUE) return Short.MIN_VALUE;
        return (short) value;
    }

    @Override
    public void moveRelative(int dx, int dy) {
        NvConnection conn = activeConn();
        if (conn == null || (dx == 0 && dy == 0)) {
            return;
        }
        conn.sendMouseMove(clampShort(dx), clampShort(dy));
    }

    @Override
    public void moveAbsolute(float nx, float ny) {
        NvConnection conn = activeConn();
        if (conn == null) {
            return;
        }
        float clampedX = Math.max(0f, Math.min(1f, nx));
        float clampedY = Math.max(0f, Math.min(1f, ny));
        short x = (short) Math.round(clampedX * REFERENCE_ABS_WIDTH);
        short y = (short) Math.round(clampedY * REFERENCE_ABS_HEIGHT);
        conn.sendMousePosition(x, y, (short) REFERENCE_ABS_WIDTH, (short) REFERENCE_ABS_HEIGHT);
    }

    @Override
    public void mouseButton(MouseButton button, boolean down) {
        NvConnection conn = activeConn();
        if (conn == null || button == null) {
            return;
        }
        if (down) {
            conn.sendMouseButtonDown(button.protocolCode);
        } else {
            conn.sendMouseButtonUp(button.protocolCode);
        }
    }

    @Override
    public void scrollHighRes(int dx, int dy) {
        NvConnection conn = activeConn();
        if (conn == null) {
            return;
        }
        if (dy != 0) {
            conn.sendMouseHighResScroll(clampShort(dy));
        }
        if (dx != 0) {
            conn.sendMouseHighResHScroll(clampShort(dx));
        }
    }

    @Override
    public void keyEvent(short protocolKeyCode, boolean down, byte modifierMask) {
        NvConnection conn = activeConn();
        if (conn == null || protocolKeyCode == 0) {
            return;
        }
        byte direction = down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP;
        conn.sendKeyboardInput(protocolKeyCode, direction, modifierMask, (byte) 0);
    }

    @Override
    public void typeUtf8(String text) {
        NvConnection conn = activeConn();
        if (conn == null || text == null || text.isEmpty()) {
            return;
        }
        List<String> chunks = KeyMap.splitUtf8Chunks(text, UTF8_CHUNK_SIZE);
        for (int i = 0; i < chunks.size(); i++) {
            final String chunk = chunks.get(i);
            if (i == 0) {
                conn.sendUtf8Text(chunk);
            } else {
                mainHandler.postDelayed(() -> {
                    NvConnection current = activeConn();
                    if (current != null) {
                        current.sendUtf8Text(chunk);
                    }
                }, i * 16L);
            }
        }
    }

    @Override
    public void pasteText(String text, boolean restoreClipboard) {
        if (text == null || text.isEmpty()) {
            return;
        }
        final NvHTTP httpConn = game.getDeckHttpConn();
        if (httpConn == null) {
            showMessage("剪贴板通道未就绪，已切换为直输");
            typeUtf8(text);
            return;
        }

        new Thread(() -> {
            String previousHostClip = null;
            try {
                if (restoreClipboard) {
                    try {
                        previousHostClip = httpConn.getClipboard();
                    } catch (Exception ignored) {
                        previousHostClip = null;
                    }
                }
                Boolean ok = httpConn.sendClipboard(text);
                if (!Boolean.TRUE.equals(ok)) {
                    mainHandler.post(() -> {
                        showMessage("主机不支持剪贴板同步，已回退为 UTF-8 直输");
                        typeUtf8(text);
                    });
                    return;
                }

                // Trigger Ctrl+V on the host after clipboard settles briefly
                mainHandler.postDelayed(() -> {
                    keyEvent(KeyMap.toProtocolKeyCode(KeyMap.VK_LCONTROL), true, (byte) 0);
                    keyEvent(KeyMap.toProtocolKeyCode(KeyMap.VK_V), true, KeyMap.MOD_CTRL);
                    mainHandler.postDelayed(() -> {
                        keyEvent(KeyMap.toProtocolKeyCode(KeyMap.VK_V), false, KeyMap.MOD_CTRL);
                        keyEvent(KeyMap.toProtocolKeyCode(KeyMap.VK_LCONTROL), false, (byte) 0);
                    }, 30);
                }, 40);

                if (restoreClipboard && previousHostClip != null) {
                    final String clipToRestore = previousHostClip;
                    mainHandler.postDelayed(() -> new Thread(() -> {
                        try {
                            httpConn.sendClipboard(clipToRestore);
                        } catch (Exception ignored) {
                        }
                    }).start(), 450);
                }
            } catch (Exception e) {
                LimeLog.warning("Deck pasteText failed: " + e.getMessage());
                mainHandler.post(() -> {
                    showMessage("剪贴板发送失败，已回退为 UTF-8 直输");
                    typeUtf8(text);
                });
            }
        }).start();
    }

    @Override
    public void syncClipboardFromHost() {
        game.getClipboard(0);
    }

    @Override
    public void syncClipboardToHost() {
        game.sendClipboard(true);
    }

    /**
     * Helper to write text directly into Android clipboard (used when pulling after PC copy).
     */
    public void setLocalClipboard(String text) {
        if (clipboardManager == null || text == null) {
            return;
        }
        ClipData data = ClipData.newPlainText(Game.CLIPBOARD_IDENTIFIER, text);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ClipDescription desc = data.getDescription();
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(Game.CLIPBOARD_IDENTIFIER, true);
            desc.setExtras(extras);
        }
        clipboardManager.setPrimaryClip(data);
    }

    @Override
    public void updateViewport(float scale, float panX, float panY) {
        if (viewportListener != null) {
            viewportListener.onViewportChanged(scale, panX, panY);
        }
    }

    @Override
    public void setCursorMode(DeckSessionState.CursorMode mode) {
        DeckSessionState.CursorMode safeMode = mode != null ? mode : DeckSessionState.CursorMode.REMOTE;
        this.state = this.state.withCursorMode(safeMode);
        if (modeListener != null) {
            modeListener.onCursorModeRequested(safeMode);
        }
    }

    @Override
    public DeckSessionState getState() {
        return state;
    }

    @Override
    public void openHostMenu() {
        mainHandler.post(() -> game.showGameMenu(null));
    }

    @Override
    public void exitDeckMode() {
        if (modeListener != null) {
            modeListener.onExitDeckRequested();
        }
    }

    @Override
    public void disconnect() {
        mainHandler.post(game::disconnect);
    }

    @Override
    public void showMessage(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        mainHandler.post(() -> Toast.makeText(game, message, Toast.LENGTH_SHORT).show());
    }
}
