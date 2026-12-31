package com.limelight.deck.ui;

import android.content.Context;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckPreferences;
import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.components.ChipViews;
import com.limelight.deck.ui.components.ControlBarView;
import com.limelight.deck.ui.components.FloatingDragHelper;
import com.limelight.deck.ui.components.KeyPanelView;
import com.limelight.deck.ui.components.SelectionPanelView;
import com.limelight.deck.ui.components.TextInputPanelView;
import com.limelight.deck.ui.components.TrackpadPanelView;
import com.limelight.deck.ui.components.VirtualKeyboardPanelView;

import java.util.EnumMap;

/**
 * Tablet / unfolded foldable adaptive layout:
 * - Pure fullscreen desktop priority
 * - Collapsible bottom/edge utility bar with sticky modifiers, selection, keys, Chinese IME float, clipboard, releaseAll
 * - Automatically collapses into a minimal corner chip when Bluetooth/USB keyboard or mouse is attached
 */
public final class TabletAdaptiveDeckView extends FrameLayout {

    public interface HostActions {
        void onToggleMouseMode();
        void onCycleZoom();
        void onOpenMoreMenu();
        void onTrackpadPrefsChanged();
        void onCycleOpacity();
        float[] getSavedPosition(String slotKey);
        void onSavePosition(String slotKey, float fracX, float fracY);
    }

    private enum PanelTab {
        TRACKPAD("触控板"),
        KEYBOARD("键盘"),
        SELECT("选字"),
        KEYS("快捷键"),
        INPUT("中文输入");

        final String label;

        PanelTab(String label) {
            this.label = label;
        }
    }

    private final DeckInputDispatcher dispatcher;
    private final HostActions actions;
    private final int marginPx;
    private final FloatingDragHelper.DraggableLinearLayout miniPill;
    private final TextView miniBadge;
    private final FloatingDragHelper.DraggableLinearLayout edgeBar;
    private final TextView modeChip;
    private final TextView zoomChip;
    private final TextView dragLockChip;
    private final TextView precisionChip;
    private final TextView metricsChip;
    private final TextView barOpacityChip;
    private final EnumMap<ModifierStateMachine.Modifier, TextView> modChips = new EnumMap<>(ModifierStateMachine.Modifier.class);

    private final LinearLayout floatingDrawer;
    private final TextView drawerOpacityChip;
    private final ControlBarView drawerControlBar;
    private final TrackpadPanelView trackpadPanel;
    private final VirtualKeyboardPanelView keyboardPanel;
    private final SelectionPanelView selectionPanel;
    private final KeyPanelView keyPanel;
    private final TextInputPanelView inputPanel;
    private final TextView[] drawerTabs = new TextView[PanelTab.values().length];

    private boolean collapsedByPeripheral = false;
    private boolean userCollapsed = false;
    private boolean drawerOpen = false;
    private PanelTab activeTab = PanelTab.INPUT;
    private PanelOpacityPreset opacityPreset;
    private int currentImeInsetPx = 0;
    private boolean drawerPendingReposition = false;
    private boolean drawerPendingReclamp = false;
    private float pendingDrawerFracX = 0.5f;
    private float pendingDrawerFracY = 0.80f;
    private final Runnable viewportResizeRunnable = this::applyViewportResize;

    public TabletAdaptiveDeckView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            SessionHistory history,
            boolean initialShowHScroll,
            PanelOpacityPreset initialOpacity,
            HostActions actions
    ) {
        super(context);
        this.dispatcher = dispatcher;
        this.actions = actions;
        this.marginPx = DeckTheme.dp(context, 8f);
        this.opacityPreset = initialOpacity != null ? initialOpacity : PanelOpacityPreset.TRANSLUCENT;

        int gap = DeckTheme.dp(context, 6f);
        int pad = DeckTheme.dp(context, 8f);

        // Minimal corner pill (visible when auto-hidden by external keyboard/mouse or collapsed by user)
        miniPill = new FloatingDragHelper.DraggableLinearLayout(
                context,
                marginPx,
                () -> currentImeInsetPx,
                (fx, fy) -> savePosition(DeckPreferences.SLOT_TABLET_PILL, fx, fy)
        );
        miniPill.setOrientation(LinearLayout.HORIZONTAL);
        miniPill.setGravity(Gravity.CENTER_VERTICAL);
        miniPill.setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_1,
                DeckTheme.BORDER,
                opacityPreset.panelBgAlpha,
                opacityPreset.strokeAlpha,
                16f,
                1f
        ));
        miniPill.setAlpha(opacityPreset.contentAlpha);
        miniPill.setPadding(DeckTheme.dp(context, 6f), DeckTheme.dp(context, 4f), DeckTheme.dp(context, 6f), DeckTheme.dp(context, 4f));

        miniPill.addView(FloatingDragHelper.createDragGrip(context), ChipViews.wrapParams(DeckTheme.dp(context, 4f)));

        miniBadge = new TextView(context);
        miniBadge.setTextColor(DeckTheme.TEXT_MUTED);
        miniBadge.setTextSize(10f);
        miniBadge.setText("外设直控");
        miniPill.addView(miniBadge, ChipViews.wrapParams(gap));

        miniPill.addView(ChipViews.createChip(context, "工具栏", true, () -> {
            userCollapsed = false;
            collapsedByPeripheral = false;
            updateBarVisibility();
        }), ChipViews.wrapParams(gap));
        miniPill.addView(ChipViews.createChip(context, "⋯", true, () -> {
            if (actions != null) actions.onOpenMoreMenu();
        }), ChipViews.wrapParams(0));

        LayoutParams miniLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        addView(miniPill, miniLp);
        miniPill.applySavedOrDefault(getSavedPosition(DeckPreferences.SLOT_TABLET_PILL), 1f, 1f);

        // Collapsible floating edge toolbar (free X/Y drag)
        edgeBar = new FloatingDragHelper.DraggableLinearLayout(
                context,
                marginPx,
                () -> currentImeInsetPx,
                (fx, fy) -> savePosition(DeckPreferences.SLOT_TABLET_BAR, fx, fy)
        );
        edgeBar.setOrientation(LinearLayout.HORIZONTAL);
        edgeBar.setGravity(Gravity.CENTER_VERTICAL);
        edgeBar.setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_0,
                DeckTheme.BORDER,
                opacityPreset.panelBgAlpha,
                opacityPreset.strokeAlpha,
                14f,
                1f
        ));
        edgeBar.setAlpha(opacityPreset.contentAlpha);
        edgeBar.setPadding(pad, DeckTheme.dp(context, 6f), pad, DeckTheme.dp(context, 6f));

        edgeBar.addView(FloatingDragHelper.createDragGrip(context), ChipViews.wrapParams(DeckTheme.dp(context, 4f)));

        metricsChip = new TextView(context);
        metricsChip.setTextColor(DeckTheme.TEXT_MUTED);
        metricsChip.setTextSize(10f);
        metricsChip.setText("PC");
        edgeBar.addView(metricsChip, ChipViews.wrapParams(gap));

        modeChip = ChipViews.createChip(context, "直触", true, () -> {
            if (actions != null) actions.onToggleMouseMode();
        });
        edgeBar.addView(modeChip, ChipViews.wrapParams(gap));

        zoomChip = ChipViews.createChip(context, "1x", true, () -> {
            if (actions != null) actions.onCycleZoom();
        });
        edgeBar.addView(zoomChip, ChipViews.wrapParams(gap));

        dragLockChip = ChipViews.createChip(context, "拖锁", true, dispatcher::toggleDragLock);
        edgeBar.addView(dragLockChip, ChipViews.wrapParams(gap));

        precisionChip = ChipViews.createChip(context, "微调", true, dispatcher::togglePrecision);
        edgeBar.addView(precisionChip, ChipViews.wrapParams(gap));

        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView mc = ChipViews.createChip(context, mod.pcLabel, true, () -> dispatcher.cycleModifier(mod));
            modChips.put(mod, mc);
            edgeBar.addView(mc, ChipViews.wrapParams(gap));
        }

        edgeBar.addView(ChipViews.createChip(context, "触控板", true, () -> toggleDrawerTab(PanelTab.TRACKPAD)),
                ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "键盘", true, () -> toggleDrawerTab(PanelTab.KEYBOARD)),
                ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "选字", true, () -> toggleDrawerTab(PanelTab.SELECT)),
                ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "按键", true, () -> toggleDrawerTab(PanelTab.KEYS)),
                ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "中文输入", true, () -> toggleDrawerTab(PanelTab.INPUT)),
                ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "粘贴", true,
                () -> dispatcher.tapKey(KeyMap.VK_V, ModifierStateMachine.Modifier.CTRL)), ChipViews.wrapParams(gap));

        TextView releaseChip = ChipViews.createChip(context, "释放", true, () -> {
            dispatcher.releaseAll();
            bridge.showMessage("已释放所有按键与拖拽锁");
        });
        ChipViews.styleChip(releaseChip, true, ChipViews.Tone.DANGER, 6f);
        edgeBar.addView(releaseChip, ChipViews.wrapParams(gap));

        barOpacityChip = ChipViews.createChip(context, opacityPreset.shortLabel, true, () -> {
            if (actions != null) actions.onCycleOpacity();
        });
        edgeBar.addView(barOpacityChip, ChipViews.wrapParams(gap));

        edgeBar.addView(ChipViews.createChip(context, "收起", true, () -> {
            userCollapsed = true;
            setDrawerOpen(false);
            updateBarVisibility();
        }), ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "⋯", true, () -> {
            if (actions != null) actions.onOpenMoreMenu();
        }), ChipViews.wrapParams(0));

        LayoutParams barLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        addView(edgeBar, barLp);
        edgeBar.applySavedOrDefault(getSavedPosition(DeckPreferences.SLOT_TABLET_BAR), 0.5f, 1f);

        // Bounded floating drawer (draggable via header / grip)
        floatingDrawer = new LinearLayout(context);
        floatingDrawer.setOrientation(LinearLayout.VERTICAL);
        floatingDrawer.setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_0,
                DeckTheme.BORDER,
                opacityPreset.panelBgAlpha,
                opacityPreset.strokeAlpha,
                14f,
                1f
        ));
        floatingDrawer.setAlpha(opacityPreset.contentAlpha);
        floatingDrawer.setPadding(pad, pad, pad, pad);
        floatingDrawer.setVisibility(View.GONE);
        floatingDrawer.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!drawerOpen || v.getVisibility() != View.VISIBLE) {
                return;
            }
            if (drawerPendingReposition) {
                drawerPendingReposition = false;
                drawerPendingReclamp = false;
                FloatingDragHelper.applyNormalizedPosition(
                        floatingDrawer, marginPx, currentImeInsetPx, pendingDrawerFracX, pendingDrawerFracY);
            } else if (drawerPendingReclamp) {
                drawerPendingReclamp = false;
                FloatingDragHelper.reclamp(floatingDrawer, marginPx, currentImeInsetPx);
            }
        });

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = gap;

        header.addView(FloatingDragHelper.createDragGrip(context), ChipViews.wrapParams(DeckTheme.dp(context, 4f)));

        PanelTab[] tabs = PanelTab.values();
        for (int i = 0; i < tabs.length; i++) {
            final PanelTab t = tabs[i];
            TextView tb = ChipViews.createChip(context, t.label, true, () -> showDrawerTab(t));
            drawerTabs[i] = tb;
            header.addView(tb, ChipViews.weightedParams(1f, gap));
        }

        drawerOpacityChip = ChipViews.createChip(context, opacityPreset.shortLabel, true, () -> {
            if (actions != null) actions.onCycleOpacity();
        });
        header.addView(drawerOpacityChip, ChipViews.wrapParams(gap));

        header.addView(ChipViews.createChip(context, "关闭", true, () -> setDrawerOpen(false)), ChipViews.wrapParams(0));

        FloatingDragHelper.attachHandleDrag(
                header,
                floatingDrawer,
                marginPx,
                () -> currentImeInsetPx,
                (fx, fy) -> savePosition(DeckPreferences.SLOT_TABLET_DRAWER, fx, fy)
        );
        floatingDrawer.addView(header, hLp);

        drawerControlBar = new ControlBarView(context, dispatcher, true);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cbLp.bottomMargin = gap;
        floatingDrawer.addView(drawerControlBar, cbLp);

        FrameLayout panelHost = new FrameLayout(context);
        trackpadPanel = new TrackpadPanelView(context, dispatcher, bridge, initialShowHScroll, true);
        trackpadPanel.setOnPrefsChanged(() -> {
            if (actions != null) actions.onTrackpadPrefsChanged();
        });
        keyboardPanel = new VirtualKeyboardPanelView(context, dispatcher, bridge, true);
        selectionPanel = new SelectionPanelView(context, dispatcher, bridge, true);
        keyPanel = new KeyPanelView(context, dispatcher, bridge, true);
        inputPanel = new TextInputPanelView(context, dispatcher, history, true);
        panelHost.addView(trackpadPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelHost.addView(keyboardPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelHost.addView(selectionPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelHost.addView(keyPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelHost.addView(inputPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        floatingDrawer.addView(panelHost, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        drawerControlBar.setCallbacks(
                () -> {
                    showDrawerTab(PanelTab.INPUT);
                    inputPanel.focusInput();
                },
                inputPanel::dismissKeyboard,
                () -> inputPanel.setPasteMode(!inputPanel.isPasteMode())
        );
        inputPanel.setOnModeChanged(this::syncState);

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int[] drawerSize = computeDrawerSize(dm.widthPixels, dm.heightPixels);
        LayoutParams drLp = new LayoutParams(drawerSize[0], drawerSize[1], Gravity.TOP | Gravity.START);
        addView(floatingDrawer, drLp);

        showDrawerTab(PanelTab.INPUT);
        updateBarVisibility();
        applyOpacity(this.opacityPreset);
    }

    public boolean isShowHorizontalScroll() {
        return trackpadPanel.isShowHorizontalScroll();
    }

    public void setAutoHideForPeripherals(boolean autoHide) {
        if (this.collapsedByPeripheral == autoHide) {
            return;
        }
        this.collapsedByPeripheral = autoHide;
        if (autoHide) {
            setDrawerOpen(false);
        }
        updateBarVisibility();
    }

    private void updateBarVisibility() {
        boolean showMini = collapsedByPeripheral || userCollapsed;
        boolean miniWasVisible = miniPill.getVisibility() == View.VISIBLE;
        boolean edgeWasVisible = edgeBar.getVisibility() == View.VISIBLE;
        miniPill.setVisibility(showMini ? View.VISIBLE : View.GONE);
        edgeBar.setVisibility(showMini ? View.GONE : View.VISIBLE);
        if (showMini && !miniWasVisible) {
            miniPill.applySavedOrDefault(getSavedPosition(DeckPreferences.SLOT_TABLET_PILL), 1f, 1f);
        } else if (!showMini && !edgeWasVisible) {
            edgeBar.applySavedOrDefault(getSavedPosition(DeckPreferences.SLOT_TABLET_BAR), 0.5f, 1f);
        }
    }

    private void toggleDrawerTab(PanelTab tab) {
        if (drawerOpen && activeTab == tab) {
            setDrawerOpen(false);
        } else {
            showDrawerTab(tab);
            setDrawerOpen(true);
        }
    }

    private void showDrawerTab(PanelTab tab) {
        this.activeTab = tab;
        trackpadPanel.setVisibility(tab == PanelTab.TRACKPAD ? View.VISIBLE : View.GONE);
        keyboardPanel.setVisibility(tab == PanelTab.KEYBOARD ? View.VISIBLE : View.GONE);
        selectionPanel.setVisibility(tab == PanelTab.SELECT ? View.VISIBLE : View.GONE);
        keyPanel.setVisibility(tab == PanelTab.KEYS ? View.VISIBLE : View.GONE);
        inputPanel.setVisibility(tab == PanelTab.INPUT ? View.VISIBLE : View.GONE);
        drawerControlBar.setVisibility(tab == PanelTab.KEYBOARD ? View.GONE : View.VISIBLE);
        syncState();
    }

    public void setDrawerOpen(boolean open) {
        boolean wasVisible = floatingDrawer.getVisibility() == View.VISIBLE;
        this.drawerOpen = open;
        if (open) {
            float[] saved = getSavedPosition(DeckPreferences.SLOT_TABLET_DRAWER);
            final float fx = (saved != null && saved.length >= 2) ? saved[0] : 0.5f;
            final float fy = (saved != null && saved.length >= 2) ? saved[1] : 0.80f;
            if (!wasVisible || floatingDrawer.isLayoutRequested()) {
                pendingDrawerFracX = fx;
                pendingDrawerFracY = fy;
                drawerPendingReposition = true;
                drawerPendingReclamp = false;
                floatingDrawer.setVisibility(View.VISIBLE);
                floatingDrawer.post(() -> {
                    if (!drawerOpen || !drawerPendingReposition || floatingDrawer.isLayoutRequested()) {
                        return;
                    }
                    drawerPendingReposition = false;
                    FloatingDragHelper.applyNormalizedPosition(
                            floatingDrawer, marginPx, currentImeInsetPx, pendingDrawerFracX, pendingDrawerFracY);
                });
            } else {
                drawerPendingReposition = false;
                drawerPendingReclamp = false;
                floatingDrawer.setVisibility(View.VISIBLE);
                FloatingDragHelper.applyNormalizedPosition(floatingDrawer, marginPx, currentImeInsetPx, fx, fy);
            }
        } else {
            drawerPendingReposition = false;
            drawerPendingReclamp = false;
            floatingDrawer.setVisibility(View.GONE);
        }
        syncState();
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        PanelOpacityPreset safe = preset != null ? preset : PanelOpacityPreset.TRANSLUCENT;
        this.opacityPreset = safe;
        Context ctx = getContext();
        miniPill.setBackground(DeckTheme.roundedRect(
                ctx, DeckTheme.SURFACE_1, DeckTheme.BORDER, safe.panelBgAlpha, safe.strokeAlpha, 16f, 1f));
        miniPill.setAlpha(safe.contentAlpha);
        edgeBar.setBackground(DeckTheme.roundedRect(
                ctx, DeckTheme.SURFACE_0, DeckTheme.BORDER, safe.panelBgAlpha, safe.strokeAlpha, 14f, 1f));
        edgeBar.setAlpha(safe.contentAlpha);
        floatingDrawer.setBackground(DeckTheme.roundedRect(
                ctx, DeckTheme.SURFACE_0, DeckTheme.BORDER, safe.panelBgAlpha, safe.strokeAlpha, 14f, 1f));
        floatingDrawer.setAlpha(safe.contentAlpha);
        barOpacityChip.setText(safe.shortLabel);
        drawerOpacityChip.setText(safe.shortLabel);
        drawerControlBar.applyOpacity(safe);
        trackpadPanel.applyOpacity(safe);
        keyboardPanel.applyOpacity(safe);
        selectionPanel.applyOpacity(safe);
        keyPanel.applyOpacity(safe);
        inputPanel.applyOpacity(safe);
        ChipViews.applyOpacityTree(this, safe);
        applyTextShadow(metricsChip, safe);
        applyTextShadow(miniBadge, safe);
    }

    public void applyBottomInset(int imeInsetPx) {
        this.currentImeInsetPx = Math.max(0, imeInsetPx);
        miniPill.reclamp();
        edgeBar.reclamp();
        FloatingDragHelper.reclamp(floatingDrawer, marginPx, currentImeInsetPx);
    }

    public void resetPositions() {
        drawerPendingReposition = false;
        drawerPendingReclamp = false;
        FloatingDragHelper.applyNormalizedPosition(miniPill, marginPx, currentImeInsetPx, 1f, 1f);
        FloatingDragHelper.applyNormalizedPosition(edgeBar, marginPx, currentImeInsetPx, 0.5f, 1f);
        FloatingDragHelper.applyNormalizedPosition(floatingDrawer, marginPx, currentImeInsetPx, 0.5f, 0.80f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        removeCallbacks(viewportResizeRunnable);
        post(viewportResizeRunnable);
    }

    private void applyViewportResize() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        int[] drawerSize = computeDrawerSize(w, h);
        LayoutParams drLp = (LayoutParams) floatingDrawer.getLayoutParams();
        boolean drawerSizeChanged = drLp != null && (drLp.width != drawerSize[0] || drLp.height != drawerSize[1]);
        if (drawerSizeChanged) {
            if (drawerOpen && floatingDrawer.getVisibility() == View.VISIBLE && !drawerPendingReposition) {
                drawerPendingReclamp = true;
            }
            drLp.width = drawerSize[0];
            drLp.height = drawerSize[1];
            floatingDrawer.setLayoutParams(drLp);
        } else if (drawerOpen && floatingDrawer.getVisibility() == View.VISIBLE) {
            FloatingDragHelper.reclamp(floatingDrawer, marginPx, currentImeInsetPx);
        }
        miniPill.reclamp();
        edgeBar.reclamp();
    }

    private int[] computeDrawerSize(int viewportW, int viewportH) {
        Context ctx = getContext();
        int maxW = Math.max(1, viewportW - DeckTheme.dp(ctx, 20f));
        int width = Math.min(DeckTheme.dp(ctx, 460f), maxW);

        int maxH = Math.max(1, viewportH - DeckTheme.dp(ctx, 80f));
        int height = Math.min(DeckTheme.dp(ctx, 300f), maxH);
        return new int[] { width, height };
    }

    private float[] getSavedPosition(String slotKey) {
        return actions != null ? actions.getSavedPosition(slotKey) : null;
    }

    private void savePosition(String slotKey, float fracX, float fracY) {
        if (actions != null) {
            actions.onSavePosition(slotKey, fracX, fracY);
        }
    }

    private static void applyTextShadow(TextView tv, PanelOpacityPreset preset) {
        if (preset == PanelOpacityPreset.TRANSPARENT) {
            tv.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        } else {
            tv.setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    public void updateHeader(DeckSessionState state, FormFactorClassifier.MouseMode mouseMode, float zoomScale) {
        if (state.rttMs > 0 || state.decodeLatencyMs > 0) {
            metricsChip.setText(state.rttMs + "ms / " + state.decodeLatencyMs + "ms");
            miniBadge.setText((state.hasExternalKeyboard || state.hasExternalMouse ? "外设直控 · " : "") + state.rttMs + "ms");
        } else {
            metricsChip.setText(state.fps + "fps");
            miniBadge.setText(state.hasExternalKeyboard || state.hasExternalMouse ? "外设直控" : "Remote Deck");
        }

        String modeLabel = mouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH ? "直触"
                : mouseMode == FormFactorClassifier.MouseMode.HARDWARE_PASSTHROUGH ? "外设直控" : "触控板";
        modeChip.setText(modeLabel);
        ChipViews.styleChip(modeChip, mouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH, ChipViews.Tone.INFO, 6f);

        zoomChip.setText(Math.round(zoomScale) + "x");
        ChipViews.styleChip(zoomChip, zoomScale > 1.05f, ChipViews.Tone.ACCENT, 6f);
    }

    public void syncState() {
        ChipViews.styleChip(dragLockChip, dispatcher.isDragLocked(), ChipViews.Tone.WARNING, 6f);
        ChipViews.styleChip(precisionChip, dispatcher.isPrecision(), ChipViews.Tone.INFO, 6f);
        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView mc = modChips.get(mod);
            if (mc != null) {
                ChipViews.styleModifierChip(mc, mod.pcLabel, dispatcher.getModifiers().getMode(mod), true);
            }
        }
        drawerControlBar.syncState(false, inputPanel.isPasteMode());
        trackpadPanel.syncState();
        keyboardPanel.syncState();
        selectionPanel.syncState();
        PanelTab[] tabs = PanelTab.values();
        for (int i = 0; i < tabs.length; i++) {
            ChipViews.styleChip(drawerTabs[i], tabs[i] == activeTab, ChipViews.Tone.ACCENT, 6f);
        }
    }
}
