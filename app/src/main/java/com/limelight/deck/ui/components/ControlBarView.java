package com.limelight.deck.ui.components;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.DeckTheme;

import java.util.EnumMap;

/**
 * Dual permanent control row:
 * - Mouse row: Left | Drag Lock | Middle | Right | Precision
 * - Sticky modifier row: Ctrl · Alt · Shift · Win · Esc · Tab · ⌫ · ⏎ · ⌨️
 */
public final class ControlBarView extends LinearLayout {
    private final DeckInputDispatcher dispatcher;
    private final boolean compact;

    private final LinearLayout mouseRow;
    private final TextView dragLockBtn;
    private final TextView precisionBtn;
    private final EnumMap<ModifierStateMachine.Modifier, TextView> modChips = new EnumMap<>(ModifierStateMachine.Modifier.class);
    private final TextView focusInputChip;
    private final TextView dismissImeChip;
    private final TextView pasteToggleChip;
    private final TextView arrowLeftChip;
    private final TextView arrowRightChip;

    private Runnable onFocusInput;
    private Runnable onDismissIme;
    private Runnable onTogglePasteMode;
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public ControlBarView(Context context, DeckInputDispatcher dispatcher, boolean compact) {
        super(context);
        this.dispatcher = dispatcher;
        this.compact = compact;
        setOrientation(VERTICAL);

        int gap = DeckTheme.dp(context, compact ? 4f : 6f);

        // Slot 0: Mouse buttons row
        mouseRow = new LinearLayout(context);
        mouseRow.setOrientation(HORIZONTAL);
        mouseRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mouseLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mouseLp.bottomMargin = gap;

        TextView leftBtn = ChipViews.createDeckButton(context, "左键", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 1));
        dragLockBtn = ChipViews.createDeckButton(context, compact ? "拖锁" : "拖拽锁", compact,
                dispatcher::toggleDragLock);
        TextView middleBtn = ChipViews.createDeckButton(context, "中键", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.MIDDLE, 1));
        TextView rightBtn = ChipViews.createDeckButton(context, "右键", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.RIGHT, 1));
        precisionBtn = ChipViews.createDeckButton(context, "🎯 微调", compact,
                dispatcher::togglePrecision);

        mouseRow.addView(leftBtn, ChipViews.weightedParams(1.0f, gap));
        mouseRow.addView(dragLockBtn, ChipViews.weightedParams(1.1f, gap));
        mouseRow.addView(middleBtn, ChipViews.weightedParams(0.85f, gap));
        mouseRow.addView(rightBtn, ChipViews.weightedParams(1.0f, gap));
        mouseRow.addView(precisionBtn, ChipViews.weightedParams(1.0f, 0));
        addView(mouseRow, mouseLp);

        // Slot 1: Scrollable sticky modifiers + essential keys
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout modRow = new LinearLayout(context);
        modRow.setOrientation(HORIZONTAL);
        modRow.setGravity(Gravity.CENTER_VERTICAL);

        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView chip = ChipViews.createChip(context, mod.pcLabel, compact,
                    () -> dispatcher.cycleModifier(mod));
            modChips.put(mod, chip);
            modRow.addView(chip, ChipViews.wrapParams(gap));
        }

        modRow.addView(ChipViews.createChip(context, "Esc", compact, () -> dispatcher.tapKey(KeyMap.VK_ESCAPE)),
                ChipViews.wrapParams(gap));
        modRow.addView(ChipViews.createChip(context, "Tab", compact, () -> dispatcher.tapKey(KeyMap.VK_TAB)),
                ChipViews.wrapParams(gap));
        modRow.addView(ChipViews.createChip(context, "⌫", compact, () -> dispatcher.tapKey(KeyMap.VK_BACK)),
                ChipViews.wrapParams(gap));
        modRow.addView(ChipViews.createChip(context, "⏎", compact, () -> dispatcher.tapKey(KeyMap.VK_RETURN)),
                ChipViews.wrapParams(gap));

        arrowLeftChip = ChipViews.createChip(context, "←", compact, () -> dispatcher.tapKey(KeyMap.VK_LEFT));
        arrowRightChip = ChipViews.createChip(context, "→", compact, () -> dispatcher.tapKey(KeyMap.VK_RIGHT));
        pasteToggleChip = ChipViews.createChip(context, "模式:直输", compact, () -> {
            if (onTogglePasteMode != null) {
                onTogglePasteMode.run();
            }
        });
        dismissImeChip = ChipViews.createChip(context, "收起键盘", compact, () -> {
            if (onDismissIme != null) {
                onDismissIme.run();
            }
        });
        focusInputChip = ChipViews.createChip(context, "⌨️", compact, () -> {
            if (onFocusInput != null) {
                onFocusInput.run();
            }
        });

        arrowLeftChip.setVisibility(View.GONE);
        arrowRightChip.setVisibility(View.GONE);
        pasteToggleChip.setVisibility(View.GONE);
        dismissImeChip.setVisibility(View.GONE);

        modRow.addView(arrowLeftChip, ChipViews.wrapParams(gap));
        modRow.addView(arrowRightChip, ChipViews.wrapParams(gap));
        modRow.addView(pasteToggleChip, ChipViews.wrapParams(gap));
        modRow.addView(dismissImeChip, ChipViews.wrapParams(gap));
        modRow.addView(focusInputChip, ChipViews.wrapParams(0));

        scroll.addView(modRow, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        syncState(false, false);
    }

    public void setCallbacks(Runnable onFocusInput, Runnable onDismissIme, Runnable onTogglePasteMode) {
        this.onFocusInput = onFocusInput;
        this.onDismissIme = onDismissIme;
        this.onTogglePasteMode = onTogglePasteMode;
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        ChipViews.applyOpacityTree(this, preset);
    }

    public void syncState(boolean compactTyping, boolean pasteMode) {
        mouseRow.setVisibility(compactTyping ? View.GONE : View.VISIBLE);
        focusInputChip.setVisibility(compactTyping ? View.GONE : View.VISIBLE);
        arrowLeftChip.setVisibility(compactTyping ? View.VISIBLE : View.GONE);
        arrowRightChip.setVisibility(compactTyping ? View.VISIBLE : View.GONE);
        pasteToggleChip.setVisibility(compactTyping ? View.VISIBLE : View.GONE);
        dismissImeChip.setVisibility(compactTyping ? View.VISIBLE : View.GONE);

        pasteToggleChip.setText(pasteMode ? "模式:粘贴" : "模式:直输");
        ChipViews.styleChip(pasteToggleChip, pasteMode, ChipViews.Tone.INFO, compact ? 6f : 7f);

        boolean dragLocked = dispatcher.isDragLocked();
        dragLockBtn.setText(dragLocked ? "松开拖拽" : (compact ? "拖锁" : "拖拽锁"));
        ChipViews.styleChip(dragLockBtn, dragLocked, ChipViews.Tone.WARNING, compact ? 6f : 8f);

        boolean precision = dispatcher.isPrecision();
        precisionBtn.setText(precision ? "微调●" : "🎯 微调");
        ChipViews.styleChip(precisionBtn, precision, ChipViews.Tone.INFO, compact ? 6f : 8f);

        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView chip = modChips.get(mod);
            if (chip != null) {
                ChipViews.styleModifierChip(chip, mod.pcLabel, dispatcher.getModifiers().getMode(mod), compact);
            }
        }
    }
}
