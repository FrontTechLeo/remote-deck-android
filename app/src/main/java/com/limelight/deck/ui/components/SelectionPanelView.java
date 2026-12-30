package com.limelight.deck.ui.components;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.DeckTheme;

/**
 * Text selection specialist panel ported from paseo-remote-deck:
 * Shift lock, double/triple click word/line select, hold-to-repeat arrow D-pad,
 * word jumps, Home/End/PgUp/PgDn, edit combos, and exact pixel nudge buttons.
 */
public final class SelectionPanelView extends ScrollView {
    private final DeckInputDispatcher dispatcher;
    private final boolean compact;
    private final TextView shiftLockBtn;
    private final TextView nudgeLabel;
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public SelectionPanelView(Context context, DeckInputDispatcher dispatcher, DeckSessionBridge bridge, boolean compact) {
        super(context);
        this.dispatcher = dispatcher;
        this.compact = compact;
        setVerticalScrollBarEnabled(false);

        int gap = DeckTheme.dp(context, compact ? 4f : 6f);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, DeckTheme.dp(context, 4f));

        // Top row: Shift lock + word/line selection
        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        topLp.bottomMargin = gap;

        shiftLockBtn = ChipViews.createDeckButton(context, "Shift 选字锁", compact, dispatcher::toggleShiftLock);
        topRow.addView(shiftLockBtn, ChipViews.weightedParams(1.4f, gap));
        topRow.addView(ChipViews.createDeckButton(context, "双击选词", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 2)), ChipViews.weightedParams(1.0f, gap));
        topRow.addView(ChipViews.createDeckButton(context, "三击选行", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 3)), ChipViews.weightedParams(1.0f, 0));
        content.addView(topRow, topLp);

        // Middle row: D-pad + Word/Home/End/Page buttons
        LinearLayout midRow = new LinearLayout(context);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        midLp.bottomMargin = gap;

        int arrowSize = compact ? 38 : 46;
        int arrowHeight = compact ? 36 : 44;
        float arrowFont = compact ? 15f : 18f;

        LinearLayout dpadCol = new LinearLayout(context);
        dpadCol.setOrientation(LinearLayout.VERTICAL);
        dpadCol.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout upWrap = new LinearLayout(context);
        upWrap.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams upLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        upLp.bottomMargin = DeckTheme.dp(context, 4f);
        upWrap.addView(ChipViews.createRepeatKeyButton(context, "↑", arrowSize + 2, arrowHeight, arrowFont,
                () -> dispatcher.tapKey(KeyMap.VK_UP)));
        dpadCol.addView(upWrap, upLp);

        LinearLayout lrRow = new LinearLayout(context);
        lrRow.setOrientation(LinearLayout.HORIZONTAL);
        lrRow.setGravity(Gravity.CENTER);
        TextView leftKey = ChipViews.createRepeatKeyButton(context, "←", arrowSize, arrowHeight, arrowFont,
                () -> dispatcher.tapKey(KeyMap.VK_LEFT));
        TextView downKey = ChipViews.createRepeatKeyButton(context, "↓", arrowSize, arrowHeight, arrowFont,
                () -> dispatcher.tapKey(KeyMap.VK_DOWN));
        TextView rightKey = ChipViews.createRepeatKeyButton(context, "→", arrowSize, arrowHeight, arrowFont,
                () -> dispatcher.tapKey(KeyMap.VK_RIGHT));
        LinearLayout.LayoutParams klp1 = new LinearLayout.LayoutParams(DeckTheme.dp(context, arrowSize), DeckTheme.dp(context, arrowHeight));
        klp1.setMarginEnd(DeckTheme.dp(context, 4f));
        lrRow.addView(leftKey, klp1);
        LinearLayout.LayoutParams klp2 = new LinearLayout.LayoutParams(DeckTheme.dp(context, arrowSize), DeckTheme.dp(context, arrowHeight));
        klp2.setMarginEnd(DeckTheme.dp(context, 4f));
        lrRow.addView(downKey, klp2);
        lrRow.addView(rightKey);
        dpadCol.addView(lrRow);

        LinearLayout.LayoutParams dpadLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        dpadLp.setMarginEnd(gap + DeckTheme.dp(context, 2f));
        midRow.addView(dpadCol, dpadLp);

        LinearLayout navCol = new LinearLayout(context);
        navCol.setOrientation(LinearLayout.VERTICAL);
        navCol.addView(twoButtonRow(context, gap,
                "词 ←", () -> dispatcher.tapKey(KeyMap.VK_LEFT, ModifierStateMachine.Modifier.CTRL),
                "词 →", () -> dispatcher.tapKey(KeyMap.VK_RIGHT, ModifierStateMachine.Modifier.CTRL)),
                bottomGapLp(gap));
        navCol.addView(twoButtonRow(context, gap,
                "行首", () -> dispatcher.tapKey(KeyMap.VK_HOME),
                "行尾", () -> dispatcher.tapKey(KeyMap.VK_END)),
                bottomGapLp(gap));
        navCol.addView(twoButtonRow(context, gap,
                "上页", () -> dispatcher.tapKey(KeyMap.VK_PRIOR),
                "下页", () -> dispatcher.tapKey(KeyMap.VK_NEXT)));
        midRow.addView(navCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        content.addView(midRow, midLp);

        // Edit row
        LinearLayout editRow = new LinearLayout(context);
        editRow.setOrientation(LinearLayout.HORIZONTAL);
        editRow.addView(ChipViews.createDeckButton(context, "全选", compact,
                () -> dispatcher.tapKey(KeyMap.VK_A, ModifierStateMachine.Modifier.CTRL)), ChipViews.weightedParams(1f, gap));
        editRow.addView(ChipViews.createDeckButton(context, "复制", compact, () -> {
            dispatcher.tapKey(KeyMap.VK_C, ModifierStateMachine.Modifier.CTRL);
            bridge.syncClipboardFromHost();
        }), ChipViews.weightedParams(1f, gap));
        editRow.addView(ChipViews.createDeckButton(context, "剪切", compact,
                () -> dispatcher.tapKey(KeyMap.VK_X, ModifierStateMachine.Modifier.CTRL)), ChipViews.weightedParams(1f, gap));
        editRow.addView(ChipViews.createDeckButton(context, "粘贴", compact,
                () -> dispatcher.tapKey(KeyMap.VK_V, ModifierStateMachine.Modifier.CTRL)), ChipViews.weightedParams(1f, gap));
        editRow.addView(ChipViews.createDeckButton(context, "撤销", compact,
                () -> dispatcher.tapKey(KeyMap.VK_Z, ModifierStateMachine.Modifier.CTRL)), ChipViews.weightedParams(1f, gap));
        editRow.addView(ChipViews.createDeckButton(context, "重做", compact,
                () -> dispatcher.tapKey(KeyMap.VK_Y, ModifierStateMachine.Modifier.CTRL)), ChipViews.weightedParams(1f, 0));
        content.addView(editRow, bottomGapLp(gap));

        // Pixel nudge row
        LinearLayout nudgeRow = new LinearLayout(context);
        nudgeRow.setOrientation(LinearLayout.HORIZONTAL);
        nudgeRow.setGravity(Gravity.CENTER_VERTICAL);
        nudgeLabel = new TextView(context);
        nudgeLabel.setText("微移");
        nudgeLabel.setTextSize(11f);
        nudgeLabel.setTextColor(DeckTheme.TEXT_MUTED);
        nudgeRow.addView(nudgeLabel, ChipViews.wrapParams(gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "←4", compact, () -> dispatcher.nudge(-4, 0)), ChipViews.weightedParams(1f, gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "←1", compact, () -> dispatcher.nudge(-1, 0)), ChipViews.weightedParams(1f, gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "↑1", compact, () -> dispatcher.nudge(0, -1)), ChipViews.weightedParams(1f, gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "↓1", compact, () -> dispatcher.nudge(0, 1)), ChipViews.weightedParams(1f, gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "→1", compact, () -> dispatcher.nudge(1, 0)), ChipViews.weightedParams(1f, gap));
        nudgeRow.addView(ChipViews.createDeckButton(context, "→4", compact, () -> dispatcher.nudge(4, 0)), ChipViews.weightedParams(1f, 0));
        content.addView(nudgeRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        syncState();
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        if (preset == PanelOpacityPreset.TRANSPARENT) {
            nudgeLabel.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        } else {
            nudgeLabel.setShadowLayer(0f, 0f, 0f, 0);
        }
        ChipViews.applyOpacityTree(this, preset);
        syncState();
    }

    public void syncState() {
        boolean locked = dispatcher.getModifiers().getMode(ModifierStateMachine.Modifier.SHIFT) == ModifierStateMachine.Mode.LOCKED;
        shiftLockBtn.setText(locked ? "Shift锁:开" : "Shift 选字锁");
        ChipViews.styleChip(shiftLockBtn, locked, ChipViews.Tone.WARNING, compact ? 6f : 8f);
    }

    private LinearLayout twoButtonRow(Context ctx, int gap, String l1, Runnable r1, String l2, Runnable r2) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(ChipViews.createDeckButton(ctx, l1, compact, r1), ChipViews.weightedParams(1f, gap));
        row.addView(ChipViews.createDeckButton(ctx, l2, compact, r2), ChipViews.weightedParams(1f, 0));
        return row;
    }

    private static LinearLayout.LayoutParams bottomGapLp(int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = gap;
        return lp;
    }
}
