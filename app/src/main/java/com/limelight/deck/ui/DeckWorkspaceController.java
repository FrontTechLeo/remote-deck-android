package com.limelight.deck.ui;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import com.limelight.Game;
import com.limelight.R;
import com.limelight.deck.bridge.ArtemisDeckAdapter;
import com.limelight.deck.bridge.DeckPreferences;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SensitivityPreset;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.input.DirectTouchController;
import com.limelight.deck.input.HardwareInputDetector;
import com.limelight.deck.input.StylusHandler;
import com.limelight.deck.ui.components.DeckRestorePill;
import com.limelight.ui.StreamContainer;

/**
 * Top-level Remote Deck coordinator mounted inside Artemis Game activity.
 * Manages:
 * - Adaptive form-factor switching (phone portrait split / phone landscape overlay / tablet adaptive)
 * - Viewport container height/margins for zero-overlap split view + soft keyboard visibility
 * - Local GPU zoom (1x / 2x / 3x / 4x) & direct-touch / stylus / external peripheral routing
 * - Safe lifecycle releaseAll() on pause, stop, rotation, mode switch, and disconnect
 * - Periodic RTT/decode metrics refresh and per-form-factor resolution profile memory
 */
public final class DeckWorkspaceController {
    private static final float[] ZOOM_STEPS = new float[] { 1f, 2f, 3f, 4f };
    private static final long METRICS_INTERVAL_MS = 1000L;

    private final Game game;
    private final FrameLayout viewportHost;
    private final StreamContainer streamContainer;
    private final FrameLayout deckRoot;
    private final DeckPreferences prefs;
    private final SessionHistory history = new SessionHistory();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final ArtemisDeckAdapter adapter;
    private final DeckInputDispatcher dispatcher;
    private final StylusHandler stylusHandler;
    private final DirectTouchController directTouchController;
    private final HardwareInputDetector hardwareDetector;

    private PhonePortraitDeckView portraitView;
    private LandscapeOverlayDeckView landscapeView;
    private TabletAdaptiveDeckView tabletView;
    private ViewGroup hostParent;
    private DeckRestorePill restorePill;

    private FormFactorClassifier.FormFactor currentFormFactor;
    private FormFactorClassifier.MouseMode currentMouseMode;
    private PanelOpacityPreset currentOpacity;
    private boolean deckActive = false;
    private boolean destroyed = false;
    private int currentImeInsetPx = 0;
    private int currentZoomIndex = 0;
    private int lastDecodeLatencyMs = 0;
    private String lastPerfSummary = "";

    private final ViewTreeObserver.OnGlobalLayoutListener imeListener = this::detectImeInset;
    private final View.OnLayoutChangeListener hostLayoutChangeListener =
            (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (destroyed) {
                    return;
                }
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                    if (restorePill != null && restorePill.getVisibility() == View.VISIBLE) {
                        restorePill.reclamp();
                    }
                }
            };
    private final Runnable metricsTicker = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !deckActive) {
                return;
            }
            adapter.refreshMetricsFromRuntime(lastDecodeLatencyMs, lastPerfSummary);
            updateAllHeaders();
            mainHandler.postDelayed(this, METRICS_INTERVAL_MS);
        }
    };

    public DeckWorkspaceController(
            Game game,
            FrameLayout viewportHost,
            StreamContainer streamContainer,
            FrameLayout deckRoot,
            String hostName,
            int videoWidth,
            int videoHeight,
            int fps,
            boolean virtualDisplayActive,
            boolean initialLocalCursor
    ) {
        this.game = game;
        this.viewportHost = viewportHost;
        this.streamContainer = streamContainer;
        this.deckRoot = deckRoot;
        this.prefs = new DeckPreferences(game);
        this.currentOpacity = prefs.getPanelOpacity();

        this.adapter = new ArtemisDeckAdapter(
                game,
                hostName,
                videoWidth,
                videoHeight,
                fps,
                virtualDisplayActive,
                initialLocalCursor,
                this::applyViewportTransform,
                new ArtemisDeckAdapter.ModeListener() {
                    @Override
                    public void onCursorModeRequested(DeckSessionState.CursorMode mode) {
                        game.applyDeckCursorMode(mode == DeckSessionState.CursorMode.LOCAL);
                        updateAllHeaders();
                    }

                    @Override
                    public void onExitDeckRequested() {
                        setDeckActive(false, true);
                    }
                }
        );

        this.dispatcher = new DeckInputDispatcher(adapter);
        this.dispatcher.setSensitivity(prefs.getSensitivity());
        this.dispatcher.setNaturalScroll(prefs.isNaturalScroll());
        this.dispatcher.setStateListener(this::syncActiveViews);

        float density = game.getResources().getDisplayMetrics().density;
        this.stylusHandler = new StylusHandler(dispatcher);
        this.directTouchController = new DirectTouchController(
                game,
                dispatcher,
                stylusHandler,
                density,
                this::applyViewportTransform
        );

        this.hardwareDetector = new HardwareInputDetector(game, this::onPeripheralsChanged);
        this.hardwareDetector.start();
        adapter.updateState(adapter.getState().withPeripherals(
                hardwareDetector.hasHardwareKeyboard(),
                hardwareDetector.hasHardwareMouse()
        ));

        rebuildForCurrentConfiguration();
        if (deckRoot.getParent() instanceof FrameLayout) {
            hostParent = (FrameLayout) deckRoot.getParent();
            hostParent.addOnLayoutChangeListener(hostLayoutChangeListener);
            restorePill = new DeckRestorePill(
                    game,
                    DeckTheme.dp(game, 10f),
                    () -> setDeckActive(true, true),
                    () -> currentImeInsetPx,
                    (fx, fy) -> prefs.setFloatingPosition(DeckPreferences.SLOT_RESTORE_PILL, fx, fy)
            );
            FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START
            );
            restorePill.setElevation(deckRoot.getElevation() + 1f);
            restorePill.setVisibility(View.GONE);
            hostParent.addView(restorePill, pillLp);
        }
        deckRoot.getViewTreeObserver().addOnGlobalLayoutListener(imeListener);

        if (prefs.isDeckEnabled()) {
            setDeckActive(true, false);
        } else {
            setDeckActive(false, false);
        }
    }

    public boolean isDeckActive() {
        return deckActive;
    }

    public void toggleDeckActive() {
        setDeckActive(!deckActive, true);
    }

    public void setDeckActive(boolean active, boolean persist) {
        if (persist) {
            prefs.setDeckEnabled(active);
        }
        boolean deckMatches = deckRoot.getVisibility() == (active ? View.VISIBLE : View.GONE);
        boolean pillMatches = restorePill == null
                || restorePill.getVisibility() == (active ? View.GONE : View.VISIBLE);
        if (this.deckActive == active && deckMatches && pillMatches) {
            return;
        }
        this.deckActive = active;
        if (active) {
            if (restorePill != null) {
                restorePill.setVisibility(View.GONE);
            }
            deckRoot.setVisibility(View.VISIBLE);
            rebuildForCurrentConfiguration();
            applyViewportLayout();
            mainHandler.removeCallbacks(metricsTicker);
            mainHandler.post(metricsTicker);
        } else {
            dispatcher.releaseAll();
            mainHandler.removeCallbacks(metricsTicker);
            deckRoot.setVisibility(View.GONE);
            if (restorePill != null) {
                restorePill.setVisibility(View.VISIBLE);
                restorePill.applySavedOrDefault(
                        prefs.getFloatingPosition(DeckPreferences.SLOT_RESTORE_PILL),
                        1f,
                        0f
                );
            }
            restoreFullViewport();
            applyViewportTransform(1f, 0f, 0f);
            if (persist) {
                adapter.showMessage("已切回经典界面，点击「快捷面板」或打开游戏菜单可随时恢复");
            }
        }
    }

    public boolean handleViewportTouch(MotionEvent event) {
        if (!deckActive) {
            return false;
        }
        if (stylusHandler.isStylusEvent(event)) {
            return stylusHandler.handle(viewportHost, event);
        }
        if (currentMouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH) {
            return directTouchController.onTouch(viewportHost, event);
        }
        // In hardware passthrough mode let Artemis native mouse/capture path handle it
        return false;
    }

    public void onConnectionStarted() {
        dispatcher.resetAfterReconnect();
        adapter.updateState(adapter.getState().withStatus(DeckSessionState.ConnectionStatus.STREAMING));
        if (currentFormFactor != null) {
            DeckSessionState st = adapter.getState();
            prefs.saveResolutionProfile(currentFormFactor, st.videoWidth, st.videoHeight, st.fps);
        }
        updateAllHeaders();
    }

    public void onConnectionTerminated() {
        dispatcher.releaseAll();
        adapter.updateState(adapter.getState().withStatus(DeckSessionState.ConnectionStatus.DISCONNECTED));
        updateAllHeaders();
    }

    public void onPerfUpdate(String perfText, int decodeLatencyMs) {
        this.lastPerfSummary = perfText != null ? perfText : "";
        if (decodeLatencyMs > 0) {
            this.lastDecodeLatencyMs = decodeLatencyMs;
        }
        if (deckActive) {
            adapter.refreshMetricsFromRuntime(lastDecodeLatencyMs, lastPerfSummary);
            updateAllHeaders();
        }
    }

    public void onConfigurationChanged(Configuration newConfig) {
        dispatcher.releaseAll();
        if (deckActive) {
            deckRoot.post(this::rebuildForCurrentConfiguration);
        }
    }

    public void onPause() {
        dispatcher.setPaused(true);
    }

    public void onResume() {
        dispatcher.setPaused(false);
    }

    public void onStop() {
        dispatcher.releaseAll();
    }

    public void onDestroy() {
        destroyed = true;
        dispatcher.releaseAll();
        history.clear();
        mainHandler.removeCallbacksAndMessages(null);
        hardwareDetector.stop();
        if (deckRoot.getViewTreeObserver().isAlive()) {
            deckRoot.getViewTreeObserver().removeOnGlobalLayoutListener(imeListener);
        }
        if (hostParent != null) {
            hostParent.removeOnLayoutChangeListener(hostLayoutChangeListener);
            if (restorePill != null) {
                hostParent.removeView(restorePill);
                restorePill = null;
            }
        }
    }

    private void onPeripheralsChanged(boolean hasKeyboard, boolean hasMouse) {
        adapter.updateState(adapter.getState().withPeripherals(hasKeyboard, hasMouse));
        if (!deckActive) {
            return;
        }
        FormFactorClassifier.MouseMode userPref = prefs.getPreferredMouseMode(currentFormFactor);
        currentMouseMode = FormFactorClassifier.resolveMouseMode(currentFormFactor, userPref, hasMouse, hasKeyboard);
        if (tabletView != null) {
            tabletView.setAutoHideForPeripherals(
                    FormFactorClassifier.shouldAutoHideVirtualControls(currentFormFactor, hasKeyboard, hasMouse)
            );
        }
        updateAllHeaders();
    }

    private void rebuildForCurrentConfiguration() {
        Configuration cfg = game.getResources().getConfiguration();
        boolean isLandscape = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int widthDp = cfg.screenWidthDp;
        int heightDp = cfg.screenHeightDp;
        FormFactorClassifier.FormFactor next = FormFactorClassifier.classify(widthDp, heightDp, isLandscape);

        currentFormFactor = next;
        FormFactorClassifier.MouseMode userPref = prefs.getPreferredMouseMode(next);
        currentMouseMode = FormFactorClassifier.resolveMouseMode(
                next,
                userPref,
                hardwareDetector.hasHardwareMouse(),
                hardwareDetector.hasHardwareKeyboard()
        );

        deckRoot.removeAllViews();
        portraitView = null;
        landscapeView = null;
        tabletView = null;

        boolean showHScroll = prefs.isShowHorizontalScroll();

        if (next == FormFactorClassifier.FormFactor.PHONE_PORTRAIT) {
            portraitView = new PhonePortraitDeckView(
                    game,
                    dispatcher,
                    adapter,
                    history,
                    prefs.getSplitRatio(),
                    showHScroll,
                    currentOpacity,
                    new PhonePortraitDeckView.HostActions() {
                        @Override
                        public void onSplitRatioChanged(double ratio) {
                            prefs.setSplitRatio(ratio);
                            applyViewportLayout();
                        }

                        @Override
                        public void onToggleMouseMode() {
                            toggleTouchMode();
                        }

                        @Override
                        public void onCycleZoom() {
                            cycleZoom();
                        }

                        @Override
                        public void onOpenMoreMenu() {
                            showMoreMenu();
                        }

                        @Override
                        public void onTrackpadPrefsChanged() {
                            persistTrackpadPrefs(portraitView != null && portraitView.isShowHorizontalScroll());
                        }
                    }
            );
            deckRoot.addView(portraitView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));
        } else if (next == FormFactorClassifier.FormFactor.PHONE_LANDSCAPE) {
            landscapeView = new LandscapeOverlayDeckView(
                    game,
                    dispatcher,
                    adapter,
                    history,
                    showHScroll,
                    currentOpacity,
                    new LandscapeOverlayDeckView.HostActions() {
                        @Override
                        public void onToggleMouseMode() {
                            toggleTouchMode();
                        }

                        @Override
                        public void onCycleZoom() {
                            cycleZoom();
                        }

                        @Override
                        public void onOpenMoreMenu() {
                            showMoreMenu();
                        }

                        @Override
                        public void onTrackpadPrefsChanged() {
                            persistTrackpadPrefs(landscapeView != null && landscapeView.isShowHorizontalScroll());
                        }

                        @Override
                        public void onCycleOpacity() {
                            cycleOpacity();
                        }

                        @Override
                        public float[] getSavedPosition(String slotKey) {
                            return prefs.getFloatingPosition(slotKey);
                        }

                        @Override
                        public void onSavePosition(String slotKey, float fracX, float fracY) {
                            prefs.setFloatingPosition(slotKey, fracX, fracY);
                        }
                    }
            );
            deckRoot.addView(landscapeView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));
            landscapeView.applyBottomInset(currentImeInsetPx);
        } else {
            tabletView = new TabletAdaptiveDeckView(
                    game,
                    dispatcher,
                    adapter,
                    history,
                    showHScroll,
                    currentOpacity,
                    new TabletAdaptiveDeckView.HostActions() {
                        @Override
                        public void onToggleMouseMode() {
                            toggleTouchMode();
                        }

                        @Override
                        public void onCycleZoom() {
                            cycleZoom();
                        }

                        @Override
                        public void onOpenMoreMenu() {
                            showMoreMenu();
                        }

                        @Override
                        public void onTrackpadPrefsChanged() {
                            persistTrackpadPrefs(tabletView != null && tabletView.isShowHorizontalScroll());
                        }

                        @Override
                        public void onCycleOpacity() {
                            cycleOpacity();
                        }

                        @Override
                        public float[] getSavedPosition(String slotKey) {
                            return prefs.getFloatingPosition(slotKey);
                        }

                        @Override
                        public void onSavePosition(String slotKey, float fracX, float fracY) {
                            prefs.setFloatingPosition(slotKey, fracX, fracY);
                        }
                    }
            );
            tabletView.setAutoHideForPeripherals(
                    FormFactorClassifier.shouldAutoHideVirtualControls(
                            next,
                            hardwareDetector.hasHardwareKeyboard(),
                            hardwareDetector.hasHardwareMouse()
                    )
            );
            deckRoot.addView(tabletView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));
            tabletView.applyBottomInset(currentImeInsetPx);
        }

        applyViewportLayout();
        updateAllHeaders();
        syncActiveViews();
    }

    private void detectImeInset() {
        if (destroyed) {
            return;
        }
        if (!deckActive && (restorePill == null || restorePill.getVisibility() != View.VISIBLE)) {
            return;
        }
        View frameAnchor = deckActive ? deckRoot : restorePill;
        View measureRoot = frameAnchor.getRootView();
        if (measureRoot == null) {
            return;
        }
        Rect visible = new Rect();
        frameAnchor.getWindowVisibleDisplayFrame(visible);
        int screenHeight = measureRoot.getHeight();
        int keypadHeight = Math.max(0, screenHeight - visible.bottom);
        int threshold = DeckTheme.dp(game, 120f);
        int nextInset = keypadHeight > threshold ? keypadHeight : 0;
        if (nextInset != currentImeInsetPx) {
            currentImeInsetPx = nextInset;
            if (deckActive) {
                if (portraitView != null) {
                    portraitView.setImeVisible(currentImeInsetPx > 0);
                }
                if (landscapeView != null) {
                    landscapeView.applyBottomInset(currentImeInsetPx);
                }
                if (tabletView != null) {
                    tabletView.applyBottomInset(currentImeInsetPx);
                }
                applyViewportLayout();
            }
            if (restorePill != null) {
                restorePill.reclamp();
            }
        }
    }

    private void applyViewportLayout() {
        if (!deckActive) {
            restoreFullViewport();
            return;
        }
        if (currentFormFactor == FormFactorClassifier.FormFactor.PHONE_PORTRAIT && portraitView != null) {
            int totalH = deckRoot.getHeight();
            if (totalH <= 0) {
                totalH = game.getResources().getDisplayMetrics().heightPixels;
            }
            int topBarH = portraitView.getTopBarHeightPx();
            int availH = Math.max(DeckTheme.dp(game, 260f), totalH - topBarH - currentImeInsetPx);
            int topStreamH;
            if (currentImeInsetPx > 0) {
                // Keep at least 140dp visible so user can see the PC text field while typing
                topStreamH = Math.max(DeckTheme.dp(game, 140f), (int) (availH * 0.56));
            } else {
                topStreamH = (int) Math.round(availH * portraitView.getSplitRatio());
            }

            FrameLayout.LayoutParams vpLp = (FrameLayout.LayoutParams) viewportHost.getLayoutParams();
            vpLp.width = FrameLayout.LayoutParams.MATCH_PARENT;
            vpLp.height = topStreamH;
            vpLp.topMargin = topBarH;
            vpLp.gravity = Gravity.TOP;
            viewportHost.setLayoutParams(vpLp);
            viewportHost.setClipChildren(true);
            viewportHost.setClipToPadding(true);

            int bottomH = Math.max(DeckTheme.dp(game, 140f), availH - topStreamH);
            portraitView.applyBottomDeckHeight(bottomH, currentImeInsetPx);
        } else {
            restoreFullViewport();
        }
    }

    private void restoreFullViewport() {
        FrameLayout.LayoutParams vpLp = (FrameLayout.LayoutParams) viewportHost.getLayoutParams();
        vpLp.width = FrameLayout.LayoutParams.MATCH_PARENT;
        vpLp.height = FrameLayout.LayoutParams.MATCH_PARENT;
        vpLp.topMargin = 0;
        vpLp.gravity = Gravity.CENTER;
        viewportHost.setLayoutParams(vpLp);
    }

    private void applyViewportTransform(float scale, float panX, float panY) {
        streamContainer.setScaleX(scale);
        streamContainer.setScaleY(scale);
        streamContainer.setTranslationX(panX);
        streamContainer.setTranslationY(panY);
        updateAllHeaders();
    }

    private void toggleTouchMode() {
        dispatcher.releaseAll();
        if (currentMouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH) {
            currentMouseMode = FormFactorClassifier.MouseMode.TRACKPAD;
        } else {
            currentMouseMode = FormFactorClassifier.MouseMode.DIRECT_TOUCH;
        }
        prefs.setPreferredMouseMode(currentFormFactor, currentMouseMode);
        updateAllHeaders();
        adapter.showMessage(currentMouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH
                ? "已切换为直触模式（双指捏合缩放）"
                : "已切换为触控板模式");
    }

    private void cycleZoom() {
        currentZoomIndex = (currentZoomIndex + 1) % ZOOM_STEPS.length;
        float scale = ZOOM_STEPS[currentZoomIndex];
        directTouchController.setViewportZoom(scale);
        applyViewportTransform(scale, 0f, 0f);
    }

    private void persistTrackpadPrefs(boolean showHScroll) {
        prefs.setSensitivity(dispatcher.getSensitivity());
        prefs.setNaturalScroll(dispatcher.isNaturalScroll());
        prefs.setShowHorizontalScroll(showHScroll);
    }

    private void cycleOpacity() {
        currentOpacity = currentOpacity.next();
        prefs.setPanelOpacity(currentOpacity);
        if (portraitView != null) {
            portraitView.applyOpacity(currentOpacity);
        }
        if (landscapeView != null) {
            landscapeView.applyOpacity(currentOpacity);
        }
        if (tabletView != null) {
            tabletView.applyOpacity(currentOpacity);
        }
        if (currentFormFactor == FormFactorClassifier.FormFactor.PHONE_PORTRAIT) {
            adapter.showMessage("面板透明度：" + currentOpacity.label + "（横屏/平板悬浮模式效果最明显）");
        } else {
            adapter.showMessage("面板透明度：" + currentOpacity.label);
        }
    }

    private void resetFloatingPositions() {
        prefs.resetFloatingPositions();
        if (landscapeView != null) {
            landscapeView.resetPositions();
        }
        if (tabletView != null) {
            tabletView.resetPositions();
        }
        if (restorePill != null) {
            restorePill.applySavedOrDefault(null, 1f, 0f);
        }
        adapter.showMessage("已重置所有悬浮面板位置");
    }

    private void syncActiveViews() {
        if (portraitView != null) portraitView.syncState();
        if (landscapeView != null) landscapeView.syncState();
        if (tabletView != null) tabletView.syncState();
    }

    private void updateAllHeaders() {
        DeckSessionState st = adapter.getState();
        float zoom = directTouchController.getScale();
        if (portraitView != null) portraitView.updateHeader(st, currentMouseMode, zoom);
        if (landscapeView != null) landscapeView.updateHeader(st, currentMouseMode);
        if (tabletView != null) tabletView.updateHeader(st, currentMouseMode, zoom);
    }

    private void showMoreMenu() {
        DeckSessionState st = adapter.getState();
        boolean isLocalCursor = st.cursorMode == DeckSessionState.CursorMode.LOCAL;
        String savedProfile = prefs.getResolutionProfileSummary(currentFormFactor);
        String profileLabel = savedProfile.isEmpty()
                ? "当前形态分辨率记忆: 未记录"
                : "当前形态分辨率记忆: " + savedProfile;

        final String[] items = new String[] {
                isLocalCursor ? "光标模式：当前本地光标（点切远端）" : "光标模式：当前远端光标（点切本地）",
                "灵敏度：" + dispatcher.getSensitivity().label + "（切换下一档）",
                dispatcher.isNaturalScroll() ? "滚动方向：自然滚动（点切传统）" : "滚动方向：传统滚动（点切自然）",
                "面板透明度：" + currentOpacity.label + "（点击切换）",
                "重置悬浮面板位置",
                "从主机获取剪贴板",
                "发送手机剪贴板到主机",
                "一键释放所有卡键与拖拽锁",
                "Artemis 原生菜单（编码/画质/命令）",
                "UAC/锁屏不可控提示",
                profileLabel,
                "切换回经典 Artemis 界面",
                "断开连接"
        };

        new AlertDialog.Builder(game)
                .setTitle("Remote Deck · " + st.hostName)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            adapter.setCursorMode(isLocalCursor
                                    ? DeckSessionState.CursorMode.REMOTE
                                    : DeckSessionState.CursorMode.LOCAL);
                            break;
                        case 1: {
                            SensitivityPreset[] all = SensitivityPreset.values();
                            int idx = (dispatcher.getSensitivity().ordinal() + 1) % all.length;
                            dispatcher.setSensitivity(all[idx]);
                            prefs.setSensitivity(all[idx]);
                            syncActiveViews();
                            adapter.showMessage("灵敏度已切为：" + all[idx].label);
                            break;
                        }
                        case 2:
                            dispatcher.setNaturalScroll(!dispatcher.isNaturalScroll());
                            prefs.setNaturalScroll(dispatcher.isNaturalScroll());
                            syncActiveViews();
                            break;
                        case 3:
                            cycleOpacity();
                            break;
                        case 4:
                            resetFloatingPositions();
                            break;
                        case 5:
                            adapter.syncClipboardFromHost();
                            break;
                        case 6:
                            adapter.syncClipboardToHost();
                            break;
                        case 7:
                            dispatcher.releaseAll();
                            adapter.showMessage("已释放所有按键与拖拽锁");
                            break;
                        case 8:
                            adapter.openHostMenu();
                            break;
                        case 9:
                            showUacHelpDialog();
                            break;
                        case 10:
                            adapter.showMessage("已记忆当前形态流配置：" + (savedProfile.isEmpty() ? "连接后自动保存" : savedProfile));
                            break;
                        case 11:
                            adapter.exitDeckMode();
                            break;
                        case 12:
                            adapter.disconnect();
                            break;
                    }
                })
                .setNegativeButton(R.string.game_menu_cancel, null)
                .show();
    }

    private void showUacHelpDialog() {
        new AlertDialog.Builder(game)
                .setTitle("UAC / 锁屏控制提示")
                .setMessage("如果遇到 Windows 管理员权限弹窗（UAC）或锁屏画面无法点击，请确认被控端 PC 上的 Apollo 已以「系统服务（System Service）」模式安装并运行。\n\n另外：若老旧机型硬解花屏，可在「Artemis 原生菜单 → 设置」中将编码切换为 H.264。")
                .setPositiveButton("知道了", null)
                .show();
    }
}
