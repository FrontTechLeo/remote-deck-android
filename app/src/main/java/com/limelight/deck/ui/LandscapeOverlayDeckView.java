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

/**
 * Phone landscape layout: fullscreen stream with a draggable collapsible edge capsule
 * that opens a compact floating drawer (trackpad / select / keys / IME input).
 */
public final class LandscapeOverlayDeckView extends FrameLayout {

    public interface HostActions {
        void onToggleMouseMode();
        void onCycleZoom();
        void onOpenMoreMenu();
        void onTrackpadPrefsChanged();
        void onCycleOpacity();
        float[] getSavedPosition(String slotKey);
        void onSavePosition(String slotKey, float fracX, float fracY);
    }

    private enum DrawerTab {
        TRACKPAD("触控"),
        KEYBOARD("键盘"),
        SELECT("选择"),
        KEYS("按键"),
        INPUT("输入");

        final String label;

        DrawerTab(String label) {
            this.label = label;
        }
    }

    private final HostActions actions;
    private final int marginPx;
    private final FloatingDragHelper.DraggableLinearLayout capsule;
    private final TextView metricsText;
    private final TextView modeBtn;
    private final LinearLayout drawer;
    private final TextView opacityChip;
    private final ControlBarView controlBar;
    private final TrackpadPanelView trackpadPanel;
    private final VirtualKeyboardPanelView keyboardPanel;
    private final SelectionPanelView selectionPanel;
    private final KeyPanelView keyPanel;
    private final TextInputPanelView inputPanel;
    private final TextView[] tabBtns = new TextView[DrawerTab.values().length];

    private boolean drawerOpen = false;
    private DrawerTab activeTab = DrawerTab.TRACKPAD;
    private PanelOpacityPreset opacityPreset;
    private int currentImeInsetPx = 0;
    private boolean drawerPendingReposition = false;
    private boolean drawerPendingReclamp = false;
    private float pendingDrawerFracX = 1f;
    private float pendingDrawerFracY = 0.55f;
    private final Runnable viewportResizeRunnable = this::applyViewportResize;

    public LandscapeOverlayDeckView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            SessionHistory history,
            boolean initialShowHScroll,
            PanelOpacityPreset initialOpacity,
            HostActions actions
    ) {
        super(context);
        this.actions = actions;
        this.marginPx = DeckTheme.dp(context, 8f);
        this.opacityPreset = initialOpacity != null ? initialOpacity : PanelOpacityPreset.TRANSLUCENT;

        int gap = DeckTheme.dp(context, 6f);
        int pad = DeckTheme.dp(context, 8f);

        // Collapsible floating capsule (free X/Y drag + tap to toggle drawer)
        capsule = new FloatingDragHelper.DraggableLinearLayout(
                context,
                marginPx,
                () -> currentImeInsetPx,
                (fx, fy) -> savePosition(DeckPreferences.SLOT_LANDSCAPE_CAPSULE, fx, fy)
        );
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        capsule.setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_1,
                DeckTheme.BORDER,
                opacityPreset.panelBgAlpha,
                opacityPreset.strokeAlpha,
                18f,
                1f
        ));
        capsule.setAlpha(opacityPreset.contentAlpha);
        capsule.setPadding(DeckTheme.dp(context, 6f), DeckTheme.dp(context, 5f), DeckTheme.dp(context, 6f), DeckTheme.dp(context, 5f));

        capsule.addView(FloatingDragHelper.createDragGrip(context), ChipViews.wrapParams(DeckTheme.dp(context, 4f)));

        metricsText = new TextView(context);
        metricsText.setTextColor(DeckTheme.TEXT_MUTED);
        metricsText.setTextSize(10f);
        metricsText.setText("Deck");
        capsule.addView(metricsText, ChipViews.wrapParams(gap));

        modeBtn = ChipViews.createChip(context, "触控", true, () -> {
            if (actions != null) actions.onToggleMouseMode();
        });
        capsule.addView(modeBtn, ChipViews.wrapParams(gap));

        TextView toggleBtn = ChipViews.createChip(context, "控制面板", true, () -> setDrawerOpen(!drawerOpen));
        ChipViews.styleChip(toggleBtn, true, ChipViews.Tone.ACCENT, 12f);
        capsule.addView(toggleBtn, ChipViews.wrapParams(gap));

        TextView moreBtn = ChipViews.createChip(context, "⋯", true, () -> {
            if (actions != null) actions.onOpenMoreMenu();
        });
        capsule.addView(moreBtn, ChipViews.wrapParams(0));

        capsule.setOnClickListener(v -> setDrawerOpen(!drawerOpen));

        LayoutParams capLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        addView(capsule, capLp);
        capsule.applySavedOrDefault(getSavedPosition(DeckPreferences.SLOT_LANDSCAPE_CAPSULE), 1f, 0f);

        // Bounded floating drawer panel (draggable via header / grip)
        drawer = new LinearLayout(context);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_0,
                DeckTheme.BORDER,
                opacityPreset.panelBgAlpha,
                opacityPreset.strokeAlpha,
                14f,
                1f
        ));
        drawer.setAlpha(opacityPreset.contentAlpha);
        drawer.setPadding(pad, pad, pad, pad);
        drawer.setVisibility(View.GONE);
        drawer.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!drawerOpen || v.getVisibility() != View.VISIBLE) {
                return;
            }
            if (drawerPendingReposition) {
                drawerPendingReposition = false;
                drawerPendingReclamp = false;
                FloatingDragHelper.applyNormalizedPosition(
                        drawer, marginPx, currentImeInsetPx, pendingDrawerFracX, pendingDrawerFracY);
            } else if (drawerPendingReclamp) {
                drawerPendingReclamp = false;
                FloatingDragHelper.reclamp(drawer, marginPx, currentImeInsetPx);
            }
        });

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = gap;

        header.addView(FloatingDragHelper.createDragGrip(context), ChipViews.wrapParams(DeckTheme.dp(context, 3f)));

        int headerGap = DeckTheme.dp(context, 4f);
        DrawerTab[] tabs = DrawerTab.values();
        for (int i = 0; i < tabs.length; i++) {
            final DrawerTab t = tabs[i];
            TextView tb = ChipViews.createChip(context, t.label, true, () -> setTab(t));
            tb.setPadding(DeckTheme.dp(context, 4f), DeckTheme.dp(context, 5f), DeckTheme.dp(context, 4f), DeckTheme.dp(context, 5f));
            tabBtns[i] = tb;
            header.addView(tb, ChipViews.weightedParams(1f, headerGap));
        }

        opacityChip = ChipViews.createChip(context, opacityPreset.shortLabel, true, () -> {
            if (actions != null) actions.onCycleOpacity();
        });
        header.addView(opacityChip, ChipViews.wrapParams(headerGap));

        TextView closeBtn = ChipViews.createChip(context, "收起", true, () -> setDrawerOpen(false));
        header.addView(closeBtn, ChipViews.wrapParams(0));

        FloatingDragHelper.attachHandleDrag(
                header,
                drawer,
                marginPx,
                () -> currentImeInsetPx,
                (fx, fy) -> savePosition(DeckPreferences.SLOT_LANDSCAPE_DRAWER, fx, fy)
        );
        drawer.addView(header, hLp);

        controlBar = new ControlBarView(context, dispatcher, true);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cbLp.bottomMargin = gap;
        drawer.addView(controlBar, cbLp);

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
        drawer.addView(panelHost, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        controlBar.setCallbacks(
                () -> {
                    setTab(DrawerTab.INPUT);
                    inputPanel.focusInput();
                },
                inputPanel::dismissKeyboard,
                () -> inputPanel.setPasteMode(!inputPanel.isPasteMode())
        );
        inputPanel.setOnModeChanged(this::syncState);

        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int[] drawerSize = computeDrawerSize(dm.widthPixels, dm.heightPixels);
        LayoutParams drLp = new LayoutParams(drawerSize[0], drawerSize[1], Gravity.TOP | Gravity.START);
        addView(drawer, drLp);

        setTab(DrawerTab.TRACKPAD);
        applyOpacity(this.opacityPreset);
    }

    public boolean isShowHorizontalScroll() {
        return trackpadPanel.isShowHorizontalScroll();
    }

    public void setDrawerOpen(boolean open) {
        boolean wasVisible = drawer.getVisibility() == View.VISIBLE;
        this.drawerOpen = open;
        if (open) {
            float[] saved = getSavedPosition(DeckPreferences.SLOT_LANDSCAPE_DRAWER);
            final float fx = (saved != null && saved.length >= 2) ? saved[0] : 1f;
            final float fy = (saved != null && saved.length >= 2) ? saved[1] : 0.55f;
            if (!wasVisible || drawer.isLayoutRequested()) {
                pendingDrawerFracX = fx;
                pendingDrawerFracY = fy;
                drawerPendingReposition = true;
                drawerPendingReclamp = false;
                drawer.setVisibility(View.VISIBLE);
                drawer.post(() -> {
                    if (!drawerOpen || !drawerPendingReposition || drawer.isLayoutRequested()) {
                        return;
                    }
                    drawerPendingReposition = false;
                    FloatingDragHelper.applyNormalizedPosition(
                            drawer, marginPx, currentImeInsetPx, pendingDrawerFracX, pendingDrawerFracY);
                });
            } else {
                drawerPendingReposition = false;
                drawerPendingReclamp = false;
                drawer.setVisibility(View.VISIBLE);
                FloatingDragHelper.applyNormalizedPosition(drawer, marginPx, currentImeInsetPx, fx, fy);
            }
        } else {
            drawerPendingReposition = false;
            drawerPendingReclamp = false;
            drawer.setVisibility(View.GONE);
        }
        syncState();
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        PanelOpacityPreset safe = preset != null ? preset : PanelOpacityPreset.TRANSLUCENT;
        this.opacityPreset = safe;
        Context ctx = getContext();
        capsule.setBackground(DeckTheme.roundedRect(
                ctx, DeckTheme.SURFACE_1, DeckTheme.BORDER, safe.panelBgAlpha, safe.strokeAlpha, 18f, 1f));
        capsule.setAlpha(safe.contentAlpha);
        drawer.setBackground(DeckTheme.roundedRect(
                ctx, DeckTheme.SURFACE_0, DeckTheme.BORDER, safe.panelBgAlpha, safe.strokeAlpha, 14f, 1f));
        drawer.setAlpha(safe.contentAlpha);
        opacityChip.setText(safe.shortLabel);
        controlBar.applyOpacity(safe);
        trackpadPanel.applyOpacity(safe);
        keyboardPanel.applyOpacity(safe);
        selectionPanel.applyOpacity(safe);
        keyPanel.applyOpacity(safe);
        inputPanel.applyOpacity(safe);
        ChipViews.applyOpacityTree(this, safe);
        applyTextShadow(metricsText, safe);
    }

    public void applyBottomInset(int imeInsetPx) {
        this.currentImeInsetPx = Math.max(0, imeInsetPx);
        capsule.reclamp();
        FloatingDragHelper.reclamp(drawer, marginPx, currentImeInsetPx);
    }

    public void resetPositions() {
        drawerPendingReposition = false;
        drawerPendingReclamp = false;
        FloatingDragHelper.applyNormalizedPosition(capsule, marginPx, currentImeInsetPx, 1f, 0f);
        FloatingDragHelper.applyNormalizedPosition(drawer, marginPx, currentImeInsetPx, 1f, 0.55f);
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
        LayoutParams drLp = (LayoutParams) drawer.getLayoutParams();
        boolean drawerSizeChanged = drLp != null && (drLp.width != drawerSize[0] || drLp.height != drawerSize[1]);
        if (drawerSizeChanged) {
            if (drawerOpen && drawer.getVisibility() == View.VISIBLE && !drawerPendingReposition) {
                drawerPendingReclamp = true;
            }
            drLp.width = drawerSize[0];
            drLp.height = drawerSize[1];
            drawer.setLayoutParams(drLp);
        } else if (drawerOpen && drawer.getVisibility() == View.VISIBLE) {
            FloatingDragHelper.reclamp(drawer, marginPx, currentImeInsetPx);
        }
        capsule.reclamp();
    }

    private int[] computeDrawerSize(int viewportW, int viewportH) {
        Context ctx = getContext();
        int maxW = Math.max(1, viewportW - DeckTheme.dp(ctx, 20f));
        int width = Math.min(DeckTheme.dp(ctx, 360f), maxW);

        int maxH = Math.max(1, viewportH - DeckTheme.dp(ctx, 20f));
        int desiredH = Math.round(viewportH * 0.78f);
        int clampedH = Math.max(DeckTheme.dp(ctx, 220f), Math.min(DeckTheme.dp(ctx, 340f), desiredH));
        int height = Math.min(clampedH, maxH);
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

    private void setTab(DrawerTab tab) {
        this.activeTab = tab;
        trackpadPanel.setVisibility(tab == DrawerTab.TRACKPAD ? View.VISIBLE : View.GONE);
        keyboardPanel.setVisibility(tab == DrawerTab.KEYBOARD ? View.VISIBLE : View.GONE);
        selectionPanel.setVisibility(tab == DrawerTab.SELECT ? View.VISIBLE : View.GONE);
        keyPanel.setVisibility(tab == DrawerTab.KEYS ? View.VISIBLE : View.GONE);
        inputPanel.setVisibility(tab == DrawerTab.INPUT ? View.VISIBLE : View.GONE);
        controlBar.setVisibility(tab == DrawerTab.KEYBOARD ? View.GONE : View.VISIBLE);
        syncState();
    }

    public void updateHeader(DeckSessionState state, FormFactorClassifier.MouseMode mouseMode) {
        if (state.rttMs > 0 || state.decodeLatencyMs > 0) {
            metricsText.setText(state.rttMs + "ms");
        } else {
            metricsText.setText(state.fps + "fps");
        }
        String modeLabel = mouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH ? "直触"
                : mouseMode == FormFactorClassifier.MouseMode.HARDWARE_PASSTHROUGH ? "外设" : "触控";
        modeBtn.setText(modeLabel);
    }

    public void syncState() {
        controlBar.syncState(false, inputPanel.isPasteMode());
        trackpadPanel.syncState();
        keyboardPanel.syncState();
        selectionPanel.syncState();
        DrawerTab[] tabs = DrawerTab.values();
        for (int i = 0; i < tabs.length; i++) {
            ChipViews.styleChip(tabBtns[i], tabs[i] == activeTab, ChipViews.Tone.ACCENT, 6f);
        }
    }
}
