package com.limelight.deck.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.core.TouchpadMath;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.components.ChipViews;
import com.limelight.deck.ui.components.ControlBarView;
import com.limelight.deck.ui.components.KeyPanelView;
import com.limelight.deck.ui.components.SelectionPanelView;
import com.limelight.deck.ui.components.TextInputPanelView;
import com.limelight.deck.ui.components.TrackpadPanelView;
import com.limelight.deck.ui.components.VirtualKeyboardPanelView;

/**
 * Phone portrait split workspace ("上屏下控"):
 * - Compact top bar (~40dp): host name, RTT/FPS badge, mode toggle, zoom 1x..4x, more menu
 * - Draggable split divider (24%–68% viewport ratio)
 * - Permanent mouse row + sticky modifier row
 * - 4 tabs (触控 / 选择 / 按键 / 输入) keeping TextInputPanelView mounted at all times
 */
public final class PhonePortraitDeckView extends FrameLayout {

    public enum Tab {
        TRACKPAD("触控"),
        KEYBOARD("键盘"),
        SELECT("选择"),
        KEYS("按键"),
        INPUT("输入");

        public final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    public interface HostActions {
        void onSplitRatioChanged(double ratio);
        void onToggleMouseMode();
        void onCycleZoom();
        void onOpenMoreMenu();
        void onTrackpadPrefsChanged();
    }

    private final DeckInputDispatcher dispatcher;
    private final DeckSessionBridge bridge;
    private final HostActions actions;

    private final LinearLayout topBar;
    private final TextView hostTitle;
    private final TextView metricsBadge;
    private final TextView modeChip;
    private final TextView zoomChip;

    private final LinearLayout bottomDeck;
    private final View splitHandle;
    private final ControlBarView controlBar;
    private final FrameLayout panelContainer;
    private final TrackpadPanelView trackpadPanel;
    private final VirtualKeyboardPanelView keyboardPanel;
    private final SelectionPanelView selectionPanel;
    private final KeyPanelView keyPanel;
    private final TextInputPanelView inputPanel;
    private final LinearLayout tabBar;
    private final TextView[] tabButtons = new TextView[Tab.values().length];

    private Tab activeTab = Tab.TRACKPAD;
    private boolean imeVisible = false;
    private double splitRatio = TouchpadMath.DEFAULT_SPLIT_RATIO;
    private float dragStartY = 0f;
    private double dragStartRatio = TouchpadMath.DEFAULT_SPLIT_RATIO;
    private PanelOpacityPreset opacityPreset;

    public PhonePortraitDeckView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            SessionHistory history,
            double initialSplitRatio,
            boolean initialShowHScroll,
            PanelOpacityPreset initialOpacity,
            HostActions actions
    ) {
        super(context);
        this.dispatcher = dispatcher;
        this.bridge = bridge;
        this.splitRatio = TouchpadMath.clampSplitRatio(initialSplitRatio);
        this.opacityPreset = initialOpacity != null ? initialOpacity : PanelOpacityPreset.TRANSLUCENT;
        this.actions = actions;

        int pad = DeckTheme.dp(context, 8f);
        int gap = DeckTheme.dp(context, 6f);

        // 1. Compact top bar (40dp)
        topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(DeckTheme.SURFACE_0);
        topBar.setPadding(pad, 0, pad, 0);

        hostTitle = new TextView(context);
        hostTitle.setTextColor(DeckTheme.TEXT_PRIMARY);
        hostTitle.setTextSize(13f);
        hostTitle.setTypeface(null, Typeface.BOLD);
        hostTitle.setSingleLine(true);
        hostTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMarginEnd(gap);
        topBar.addView(hostTitle, titleLp);

        metricsBadge = new TextView(context);
        metricsBadge.setTextColor(DeckTheme.TEXT_MUTED);
        metricsBadge.setTextSize(10f);
        metricsBadge.setSingleLine(true);
        metricsBadge.setPadding(DeckTheme.dp(context, 5f), DeckTheme.dp(context, 2f), DeckTheme.dp(context, 5f), DeckTheme.dp(context, 2f));
        metricsBadge.setBackground(DeckTheme.roundedRect(context, DeckTheme.SURFACE_2, DeckTheme.BORDER, 5f, 1f));
        topBar.addView(metricsBadge, ChipViews.wrapParams(gap));

        modeChip = ChipViews.createChip(context, "触控", true, () -> {
            if (actions != null) actions.onToggleMouseMode();
        });
        topBar.addView(modeChip, ChipViews.wrapParams(gap));

        zoomChip = ChipViews.createChip(context, "1x", true, () -> {
            if (actions != null) actions.onCycleZoom();
        });
        topBar.addView(zoomChip, ChipViews.wrapParams(gap));

        TextView moreChip = ChipViews.createChip(context, "⋯", true, () -> {
            if (actions != null) actions.onOpenMoreMenu();
        });
        topBar.addView(moreChip, ChipViews.wrapParams(0));

        addView(topBar, new LayoutParams(LayoutParams.MATCH_PARENT, DeckTheme.dp(context, 40f), Gravity.TOP));

        // 2. Bottom deck pinned to bottom
        bottomDeck = new LinearLayout(context);
        bottomDeck.setOrientation(LinearLayout.VERTICAL);
        bottomDeck.setBackgroundColor(DeckTheme.SURFACE_0);

        // Draggable split handle
        splitHandle = new View(context);
        LinearLayout handleWrap = new LinearLayout(context);
        handleWrap.setGravity(Gravity.CENTER);
        handleWrap.setBackgroundColor(DeckTheme.SURFACE_0);
        View barIndicator = new View(context);
        barIndicator.setBackground(DeckTheme.roundedRect(context, DeckTheme.BORDER, DeckTheme.BORDER, 2f, 0f));
        handleWrap.addView(barIndicator, new LinearLayout.LayoutParams(DeckTheme.dp(context, 44f), DeckTheme.dp(context, 4f)));
        handleWrap.setOnTouchListener((v, event) -> handleDividerTouch(event));
        bottomDeck.addView(handleWrap, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, DeckTheme.dp(context, 18f)));
        this.splitHandle.setVisibility(View.GONE);

        LinearLayout inner = new LinearLayout(context);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(pad, DeckTheme.dp(context, 2f), pad, pad);

        controlBar = new ControlBarView(context, dispatcher, false);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cbLp.bottomMargin = gap;
        inner.addView(controlBar, cbLp);

        // Panel container keeps all 4 views attached (toggling VISIBILITY) so TextInputPanelView never remounts
        panelContainer = new FrameLayout(context);
        trackpadPanel = new TrackpadPanelView(context, dispatcher, bridge, initialShowHScroll, false);
        trackpadPanel.setOnPrefsChanged(() -> {
            if (actions != null) actions.onTrackpadPrefsChanged();
        });
        keyboardPanel = new VirtualKeyboardPanelView(context, dispatcher, bridge, false);
        selectionPanel = new SelectionPanelView(context, dispatcher, bridge, false);
        keyPanel = new KeyPanelView(context, dispatcher, bridge, false);
        inputPanel = new TextInputPanelView(context, dispatcher, history, false);

        panelContainer.addView(trackpadPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelContainer.addView(keyboardPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelContainer.addView(selectionPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelContainer.addView(keyPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        panelContainer.addView(inputPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        pcLp.bottomMargin = gap;
        inner.addView(panelContainer, pcLp);

        // Bottom 5-tab switcher
        tabBar = new LinearLayout(context);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        int tabGap = DeckTheme.dp(context, 4f);
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final Tab t = tabs[i];
            TextView btn = ChipViews.createDeckButton(context, t.label, false, () -> setActiveTab(t));
            tabButtons[i] = btn;
            tabBar.addView(btn, ChipViews.weightedParams(1f, i == tabs.length - 1 ? 0 : tabGap));
        }
        inner.addView(tabBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        bottomDeck.addView(inner, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(bottomDeck, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        controlBar.setCallbacks(
                () -> {
                    setActiveTab(Tab.INPUT);
                    inputPanel.focusInput();
                },
                inputPanel::dismissKeyboard,
                () -> inputPanel.setPasteMode(!inputPanel.isPasteMode())
        );
        inputPanel.setOnModeChanged(this::syncState);

        setActiveTab(Tab.TRACKPAD);
        applyOpacity(this.opacityPreset);
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        PanelOpacityPreset safe = preset != null ? preset : PanelOpacityPreset.TRANSLUCENT;
        this.opacityPreset = safe;
        controlBar.applyOpacity(safe);
        trackpadPanel.applyOpacity(safe);
        keyboardPanel.applyOpacity(safe);
        selectionPanel.applyOpacity(safe);
        keyPanel.applyOpacity(safe);
        inputPanel.applyOpacity(safe);
        ChipViews.applyOpacityTree(this, safe);
    }

    public int getTopBarHeightPx() {
        return DeckTheme.dp(getContext(), 40f);
    }

    public double getSplitRatio() {
        return splitRatio;
    }

    public boolean isShowHorizontalScroll() {
        return trackpadPanel.isShowHorizontalScroll();
    }

    public void setActiveTab(Tab tab) {
        this.activeTab = tab;
        trackpadPanel.setVisibility(tab == Tab.TRACKPAD ? View.VISIBLE : View.GONE);
        keyboardPanel.setVisibility(tab == Tab.KEYBOARD ? View.VISIBLE : View.GONE);
        selectionPanel.setVisibility(tab == Tab.SELECT ? View.VISIBLE : View.GONE);
        keyPanel.setVisibility(tab == Tab.KEYS ? View.VISIBLE : View.GONE);
        inputPanel.setVisibility(tab == Tab.INPUT ? View.VISIBLE : View.GONE);
        controlBar.setVisibility(tab == Tab.KEYBOARD ? View.GONE : View.VISIBLE);
        syncState();
    }

    public void setImeVisible(boolean visible) {
        if (this.imeVisible == visible) {
            return;
        }
        this.imeVisible = visible;
        syncState();
    }

    /**
     * Sizes the bottom deck height to fill below the top stream viewport.
     */
    public void applyBottomDeckHeight(int bottomHeightPx, int bottomInsetPx) {
        LayoutParams lp = (LayoutParams) bottomDeck.getLayoutParams();
        boolean compactTyping = imeVisible && activeTab == Tab.INPUT;
        if (compactTyping) {
            lp.height = LayoutParams.WRAP_CONTENT;
        } else {
            lp.height = Math.max(DeckTheme.dp(getContext(), 160f), bottomHeightPx);
        }
        lp.bottomMargin = bottomInsetPx;
        bottomDeck.setLayoutParams(lp);
        LinearLayout.LayoutParams pcLp = (LinearLayout.LayoutParams) panelContainer.getLayoutParams();
        if (compactTyping) {
            pcLp.height = LayoutParams.WRAP_CONTENT;
            pcLp.weight = 0f;
        } else {
            pcLp.height = 0;
            pcLp.weight = 1f;
        }
        panelContainer.setLayoutParams(pcLp);
    }

    public void updateHeader(DeckSessionState state, FormFactorClassifier.MouseMode mouseMode, float zoomScale) {
        hostTitle.setText(state.hostName);
        if (state.rttMs > 0 || state.decodeLatencyMs > 0) {
            metricsBadge.setText(state.rttMs + "ms / " + state.decodeLatencyMs + "ms");
        } else if (state.status == DeckSessionState.ConnectionStatus.STREAMING) {
            metricsBadge.setText(state.fps + "fps");
        } else {
            metricsBadge.setText("连接中");
        }

        String modeLabel = mouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH ? "直触"
                : mouseMode == FormFactorClassifier.MouseMode.HARDWARE_PASSTHROUGH ? "外设" : "触控";
        modeChip.setText(modeLabel);
        ChipViews.styleChip(modeChip, mouseMode == FormFactorClassifier.MouseMode.DIRECT_TOUCH, ChipViews.Tone.INFO, 6f);

        int z = Math.round(zoomScale);
        zoomChip.setText(z + "x");
        ChipViews.styleChip(zoomChip, zoomScale > 1.05f, ChipViews.Tone.ACCENT, 6f);
    }

    public void syncState() {
        boolean compactTyping = imeVisible && activeTab == Tab.INPUT;
        tabBar.setVisibility(compactTyping ? View.GONE : View.VISIBLE);
        inputPanel.setCompactTyping(compactTyping);
        controlBar.syncState(compactTyping, inputPanel.isPasteMode());
        trackpadPanel.syncState();
        keyboardPanel.syncState();
        selectionPanel.syncState();

        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            ChipViews.styleChip(tabButtons[i], tabs[i] == activeTab, ChipViews.Tone.ACCENT, 8f);
        }
    }

    private boolean handleDividerTouch(MotionEvent event) {
        int totalH = Math.max(1, getHeight() - getTopBarHeightPx());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragStartY = event.getRawY();
                dragStartRatio = splitRatio;
                return true;
            case MotionEvent.ACTION_MOVE:
                float deltaY = event.getRawY() - dragStartY;
                double next = TouchpadMath.clampSplitRatio(dragStartRatio + deltaY / totalH);
                if (Math.abs(next - splitRatio) > 0.002) {
                    splitRatio = next;
                    if (actions != null) {
                        actions.onSplitRatioChanged(splitRatio);
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return false;
        }
    }
}
