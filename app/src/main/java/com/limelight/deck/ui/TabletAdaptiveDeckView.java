package com.limelight.deck.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.components.ChipViews;
import com.limelight.deck.ui.components.ControlBarView;
import com.limelight.deck.ui.components.KeyPanelView;
import com.limelight.deck.ui.components.SelectionPanelView;
import com.limelight.deck.ui.components.TextInputPanelView;
import com.limelight.deck.ui.components.TrackpadPanelView;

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
    }

    private enum PanelTab {
        TRACKPAD("触控板"),
        SELECT("选字"),
        KEYS("快捷键"),
        INPUT("中文输入");

        final String label;

        PanelTab(String label) {
            this.label = label;
        }
    }

    private final DeckInputDispatcher dispatcher;
    private final LinearLayout miniPill;
    private final TextView miniBadge;
    private final LinearLayout edgeBar;
    private final TextView modeChip;
    private final TextView zoomChip;
    private final TextView dragLockChip;
    private final TextView precisionChip;
    private final TextView metricsChip;
    private final EnumMap<ModifierStateMachine.Modifier, TextView> modChips = new EnumMap<>(ModifierStateMachine.Modifier.class);

    private final LinearLayout floatingDrawer;
    private final ControlBarView drawerControlBar;
    private final TrackpadPanelView trackpadPanel;
    private final SelectionPanelView selectionPanel;
    private final KeyPanelView keyPanel;
    private final TextInputPanelView inputPanel;
    private final TextView[] drawerTabs = new TextView[PanelTab.values().length];

    private boolean collapsedByPeripheral = false;
    private boolean userCollapsed = false;
    private boolean drawerOpen = false;
    private PanelTab activeTab = PanelTab.INPUT;

    public TabletAdaptiveDeckView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            SessionHistory history,
            boolean initialShowHScroll,
            HostActions actions
    ) {
        super(context);
        this.dispatcher = dispatcher;

        int gap = DeckTheme.dp(context, 6f);
        int pad = DeckTheme.dp(context, 8f);

        // Minimal corner pill (visible when auto-hidden by external keyboard/mouse or collapsed by user)
        miniPill = new LinearLayout(context);
        miniPill.setOrientation(LinearLayout.HORIZONTAL);
        miniPill.setGravity(Gravity.CENTER_VERTICAL);
        miniPill.setBackground(DeckTheme.roundedRect(context, DeckTheme.PILL_BG, DeckTheme.BORDER, 16f, 1f));
        miniPill.setPadding(DeckTheme.dp(context, 10f), DeckTheme.dp(context, 4f), DeckTheme.dp(context, 6f), DeckTheme.dp(context, 4f));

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

        LayoutParams miniLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        miniLp.bottomMargin = DeckTheme.dp(context, 10f);
        miniLp.setMarginEnd(DeckTheme.dp(context, 12f));
        addView(miniPill, miniLp);

        // Collapsible floating edge toolbar centered at bottom
        edgeBar = new LinearLayout(context);
        edgeBar.setOrientation(LinearLayout.HORIZONTAL);
        edgeBar.setGravity(Gravity.CENTER_VERTICAL);
        edgeBar.setBackground(DeckTheme.roundedRect(context, DeckTheme.OVERLAY_BG, DeckTheme.BORDER, 14f, 1f));
        edgeBar.setPadding(pad, DeckTheme.dp(context, 6f), pad, DeckTheme.dp(context, 6f));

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

        edgeBar.addView(ChipViews.createChip(context, "收起", true, () -> {
            userCollapsed = true;
            setDrawerOpen(false);
            updateBarVisibility();
        }), ChipViews.wrapParams(gap));
        edgeBar.addView(ChipViews.createChip(context, "⋯", true, () -> {
            if (actions != null) actions.onOpenMoreMenu();
        }), ChipViews.wrapParams(0));

        LayoutParams barLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        barLp.bottomMargin = DeckTheme.dp(context, 10f);
        addView(edgeBar, barLp);

        // Floating drawer above edge toolbar
        floatingDrawer = new LinearLayout(context);
        floatingDrawer.setOrientation(LinearLayout.VERTICAL);
        floatingDrawer.setBackground(DeckTheme.roundedRect(context, DeckTheme.OVERLAY_BG, DeckTheme.BORDER, 14f, 1f));
        floatingDrawer.setPadding(pad, pad, pad, pad);
        floatingDrawer.setVisibility(View.GONE);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = gap;
        PanelTab[] tabs = PanelTab.values();
        for (int i = 0; i < tabs.length; i++) {
            final PanelTab t = tabs[i];
            TextView tb = ChipViews.createChip(context, t.label, true, () -> showDrawerTab(t));
            drawerTabs[i] = tb;
            header.addView(tb, ChipViews.weightedParams(1f, gap));
        }
        header.addView(ChipViews.createChip(context, "关闭", true, () -> setDrawerOpen(false)), ChipViews.wrapParams(0));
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
        selectionPanel = new SelectionPanelView(context, dispatcher, bridge, true);
        keyPanel = new KeyPanelView(context, dispatcher, bridge, true);
        inputPanel = new TextInputPanelView(context, dispatcher, history, true);
        panelHost.addView(trackpadPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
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

        LayoutParams drLp = new LayoutParams(DeckTheme.dp(context, 460f), DeckTheme.dp(context, 300f), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        drLp.bottomMargin = DeckTheme.dp(context, 58f);
        addView(floatingDrawer, drLp);

        showDrawerTab(PanelTab.INPUT);
        updateBarVisibility();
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
        miniPill.setVisibility(showMini ? View.VISIBLE : View.GONE);
        edgeBar.setVisibility(showMini ? View.GONE : View.VISIBLE);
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
        selectionPanel.setVisibility(tab == PanelTab.SELECT ? View.VISIBLE : View.GONE);
        keyPanel.setVisibility(tab == PanelTab.KEYS ? View.VISIBLE : View.GONE);
        inputPanel.setVisibility(tab == PanelTab.INPUT ? View.VISIBLE : View.GONE);
        syncState();
    }

    public void setDrawerOpen(boolean open) {
        this.drawerOpen = open;
        floatingDrawer.setVisibility(open ? View.VISIBLE : View.GONE);
        syncState();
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
        selectionPanel.syncState();
        PanelTab[] tabs = PanelTab.values();
        for (int i = 0; i < tabs.length; i++) {
            ChipViews.styleChip(drawerTabs[i], tabs[i] == activeTab, ChipViews.Tone.ACCENT, 6f);
        }
    }
}
