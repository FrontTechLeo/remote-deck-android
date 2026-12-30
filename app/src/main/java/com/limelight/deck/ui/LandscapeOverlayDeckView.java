package com.limelight.deck.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.bridge.DeckSessionState;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.components.ChipViews;
import com.limelight.deck.ui.components.ControlBarView;
import com.limelight.deck.ui.components.KeyPanelView;
import com.limelight.deck.ui.components.SelectionPanelView;
import com.limelight.deck.ui.components.TextInputPanelView;
import com.limelight.deck.ui.components.TrackpadPanelView;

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
    }

    private enum DrawerTab {
        TRACKPAD("触控"),
        SELECT("选择"),
        KEYS("按键"),
        INPUT("输入");

        final String label;

        DrawerTab(String label) {
            this.label = label;
        }
    }

    private final LinearLayout capsule;
    private final TextView metricsText;
    private final TextView modeBtn;
    private final LinearLayout drawer;
    private final ControlBarView controlBar;
    private final TrackpadPanelView trackpadPanel;
    private final SelectionPanelView selectionPanel;
    private final KeyPanelView keyPanel;
    private final TextInputPanelView inputPanel;
    private final TextView[] tabBtns = new TextView[DrawerTab.values().length];

    private boolean drawerOpen = false;
    private DrawerTab activeTab = DrawerTab.TRACKPAD;
    private float capsuleDragStartY;
    private float capsuleStartTranslationY;
    private boolean capsuleDragging;

    public LandscapeOverlayDeckView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            SessionHistory history,
            boolean initialShowHScroll,
            HostActions actions
    ) {
        super(context);

        int gap = DeckTheme.dp(context, 6f);
        int pad = DeckTheme.dp(context, 8f);

        // Collapsible floating capsule on the right edge
        capsule = new LinearLayout(context);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        capsule.setBackground(DeckTheme.roundedRect(context, DeckTheme.PILL_BG, DeckTheme.BORDER, 18f, 1f));
        capsule.setPadding(DeckTheme.dp(context, 10f), DeckTheme.dp(context, 5f), DeckTheme.dp(context, 6f), DeckTheme.dp(context, 5f));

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

        // Allow vertical dragging of the edge capsule so it never blocks PC UI
        capsule.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    capsuleDragStartY = event.getRawY();
                    capsuleStartTranslationY = capsule.getTranslationY();
                    capsuleDragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = event.getRawY() - capsuleDragStartY;
                    if (Math.abs(dy) > DeckTheme.dp(context, 6f)) {
                        capsuleDragging = true;
                        capsule.setTranslationY(capsuleStartTranslationY + dy);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!capsuleDragging) {
                        setDrawerOpen(!drawerOpen);
                    }
                    return true;
                default:
                    return false;
            }
        });

        LayoutParams capLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        capLp.topMargin = DeckTheme.dp(context, 12f);
        capLp.setMarginEnd(DeckTheme.dp(context, 12f));
        addView(capsule, capLp);

        // Floating drawer panel
        drawer = new LinearLayout(context);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackground(DeckTheme.roundedRect(context, DeckTheme.OVERLAY_BG, DeckTheme.BORDER, 14f, 1f));
        drawer.setPadding(pad, pad, pad, pad);
        drawer.setVisibility(View.GONE);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = gap;

        DrawerTab[] tabs = DrawerTab.values();
        for (int i = 0; i < tabs.length; i++) {
            final DrawerTab t = tabs[i];
            TextView tb = ChipViews.createChip(context, t.label, true, () -> setTab(t));
            tabBtns[i] = tb;
            header.addView(tb, ChipViews.weightedParams(1f, gap));
        }
        TextView closeBtn = ChipViews.createChip(context, "收起", true, () -> setDrawerOpen(false));
        header.addView(closeBtn, ChipViews.wrapParams(0));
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
        selectionPanel = new SelectionPanelView(context, dispatcher, bridge, true);
        keyPanel = new KeyPanelView(context, dispatcher, bridge, true);
        inputPanel = new TextInputPanelView(context, dispatcher, history, true);

        panelHost.addView(trackpadPanel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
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

        LayoutParams drLp = new LayoutParams(DeckTheme.dp(context, 360f), LayoutParams.MATCH_PARENT, Gravity.END);
        drLp.topMargin = DeckTheme.dp(context, 52f);
        drLp.bottomMargin = DeckTheme.dp(context, 10f);
        drLp.setMarginEnd(DeckTheme.dp(context, 10f));
        addView(drawer, drLp);

        setTab(DrawerTab.TRACKPAD);
    }

    public boolean isShowHorizontalScroll() {
        return trackpadPanel.isShowHorizontalScroll();
    }

    public void setDrawerOpen(boolean open) {
        this.drawerOpen = open;
        drawer.setVisibility(open ? View.VISIBLE : View.GONE);
        syncState();
    }

    private void setTab(DrawerTab tab) {
        this.activeTab = tab;
        trackpadPanel.setVisibility(tab == DrawerTab.TRACKPAD ? View.VISIBLE : View.GONE);
        selectionPanel.setVisibility(tab == DrawerTab.SELECT ? View.VISIBLE : View.GONE);
        keyPanel.setVisibility(tab == DrawerTab.KEYS ? View.VISIBLE : View.GONE);
        inputPanel.setVisibility(tab == DrawerTab.INPUT ? View.VISIBLE : View.GONE);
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
        selectionPanel.syncState();
        DrawerTab[] tabs = DrawerTab.values();
        for (int i = 0; i < tabs.length; i++) {
            ChipViews.styleChip(tabBtns[i], tabs[i] == activeTab, ChipViews.Tone.ACCENT, 6f);
        }
    }
}
