package com.limelight.deck.ui.components;

import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SessionHistory;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.DeckTheme;

import java.util.List;

/**
 * IME-isolated Chinese/voice text input panel.
 * Guarantees the exact same EditText instance remains mounted across soft-keyboard open/close
 * transitions so Android IME composition and focus are never lost (mirrors keyboard-check.mjs).
 */
public final class TextInputPanelView extends LinearLayout {
    private final DeckInputDispatcher dispatcher;
    private final SessionHistory history;
    private final boolean compact;

    private final LinearLayout togglesRow;
    private final EditText editText;
    private final TextView compactSendBtn;
    private final LinearLayout fullActionRow;
    private final TextView fullSendBtn;
    private final HorizontalScrollView historyScroll;
    private final LinearLayout historyRow;

    private final TextView typeModeChip;
    private final TextView pasteModeChip;
    private final TextView restoreClipChip;
    private final TextView appendEnterChip;
    private final TextView autoClearChip;

    private boolean pasteMode = false;
    private boolean restoreClipboard = true;
    private boolean appendEnter = false;
    private boolean autoClear = true;
    private boolean compactTyping = false;
    private Runnable onModeChanged;
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public TextInputPanelView(Context context, DeckInputDispatcher dispatcher, SessionHistory history, boolean compact) {
        super(context);
        this.dispatcher = dispatcher;
        this.history = history;
        this.compact = compact;
        setOrientation(VERTICAL);

        int gap = DeckTheme.dp(context, compact ? 4f : 6f);

        // Slot 0: Mode toggles (hidden when soft keyboard is open)
        togglesRow = new LinearLayout(context);
        togglesRow.setOrientation(HORIZONTAL);
        togglesRow.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView toggleScroll = new HorizontalScrollView(context);
        toggleScroll.setHorizontalScrollBarEnabled(false);

        typeModeChip = ChipViews.createChip(context, "UTF-8直输", compact, () -> setPasteMode(false));
        pasteModeChip = ChipViews.createChip(context, "剪贴板粘贴", compact, () -> setPasteMode(true));
        restoreClipChip = ChipViews.createChip(context, "恢复剪贴板", compact, () -> {
            restoreClipboard = !restoreClipboard;
            syncState();
        });
        appendEnterChip = ChipViews.createChip(context, "+回车", compact, () -> {
            appendEnter = !appendEnter;
            syncState();
        });
        autoClearChip = ChipViews.createChip(context, "自动清空", compact, () -> {
            autoClear = !autoClear;
            syncState();
        });

        togglesRow.addView(typeModeChip, ChipViews.wrapParams(gap));
        togglesRow.addView(pasteModeChip, ChipViews.wrapParams(gap));
        togglesRow.addView(restoreClipChip, ChipViews.wrapParams(gap));
        togglesRow.addView(appendEnterChip, ChipViews.wrapParams(gap));
        togglesRow.addView(autoClearChip, ChipViews.wrapParams(0));
        toggleScroll.addView(togglesRow);
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        toggleLp.bottomMargin = gap;
        addView(toggleScroll, toggleLp);

        // Slot 1: STABLE EditText container (never recreated when keyboard opens/closes!)
        LinearLayout inputRow = new LinearLayout(context);
        inputRow.setOrientation(HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams inputRowLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        inputRowLp.bottomMargin = gap;

        editText = new EditText(context);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editText.setGravity(Gravity.TOP | Gravity.START);
        editText.setTextColor(DeckTheme.TEXT_PRIMARY);
        editText.setHintTextColor(DeckTheme.TEXT_MUTED);
        editText.setTextSize(14f);
        int ep = DeckTheme.dp(context, 10f);
        editText.setPadding(ep, ep, ep, ep);
        editText.setMinHeight(DeckTheme.dp(context, compact ? 52f : 68f));
        editText.setMaxHeight(DeckTheme.dp(context, 120f));
        editText.setBackground(DeckTheme.roundedRect(context, DeckTheme.SURFACE_1, DeckTheme.BORDER, 10f, 1f));
        inputRow.addView(editText, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        compactSendBtn = ChipViews.createDeckButton(context, "发送", true, () -> submit(null));
        ChipViews.styleChip(compactSendBtn, true, ChipViews.Tone.ACCENT, 8f);
        LinearLayout.LayoutParams cSendLp = new LinearLayout.LayoutParams(
                DeckTheme.dp(context, 58f),
                DeckTheme.dp(context, 42f)
        );
        cSendLp.setMarginStart(gap);
        compactSendBtn.setVisibility(View.GONE);
        inputRow.addView(compactSendBtn, cSendLp);
        addView(inputRow, inputRowLp);

        // Slot 2: Full action row (hidden while soft keyboard is open)
        fullActionRow = new LinearLayout(context);
        fullActionRow.setOrientation(HORIZONTAL);
        fullSendBtn = ChipViews.createDeckButton(context, "直输发送", compact, () -> submit(null));
        ChipViews.styleChip(fullSendBtn, true, ChipViews.Tone.ACCENT, 8f);
        fullActionRow.addView(fullSendBtn, ChipViews.weightedParams(2f, gap));
        fullActionRow.addView(ChipViews.createDeckButton(context, "仅回车 ⏎", compact,
                () -> dispatcher.tapKey(KeyMap.VK_RETURN)), ChipViews.weightedParams(1f, gap));
        fullActionRow.addView(ChipViews.createDeckButton(context, "清空", compact,
                () -> editText.setText("")), ChipViews.weightedParams(0.75f, 0));
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        actionLp.bottomMargin = gap;
        addView(fullActionRow, actionLp);

        // Slot 3: In-memory recent send history (max 8 items)
        historyScroll = new HorizontalScrollView(context);
        historyScroll.setHorizontalScrollBarEnabled(false);
        historyRow = new LinearLayout(context);
        historyRow.setOrientation(HORIZONTAL);
        historyScroll.addView(historyRow);
        addView(historyScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        syncState();
    }

    public boolean isPasteMode() {
        return pasteMode;
    }

    public void setPasteMode(boolean pasteMode) {
        this.pasteMode = pasteMode;
        syncState();
        if (onModeChanged != null) {
            onModeChanged.run();
        }
    }

    public void setOnModeChanged(Runnable onModeChanged) {
        this.onModeChanged = onModeChanged;
    }

    /**
     * Updates panel translucency without recreating, detaching, or re-adding editText.
     */
    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        editText.setBackground(DeckTheme.roundedRect(
                getContext(),
                DeckTheme.SURFACE_1,
                DeckTheme.BORDER,
                preset.inputBgAlpha,
                preset.strokeAlpha,
                10f,
                1f
        ));
        if (preset == PanelOpacityPreset.TRANSPARENT) {
            editText.setShadowLayer(4f, 0f, 1f, 0xCC000000);
        } else {
            editText.setShadowLayer(0f, 0f, 0f, 0);
        }
        ChipViews.applyOpacityTree(this, preset);
    }

    public void setCompactTyping(boolean compactTyping) {
        if (this.compactTyping == compactTyping) {
            return;
        }
        this.compactTyping = compactTyping;
        LinearLayout.LayoutParams inputRowLp = (LinearLayout.LayoutParams) ((View) editText.getParent()).getLayoutParams();
        if (compactTyping) {
            inputRowLp.height = LayoutParams.WRAP_CONTENT;
            inputRowLp.weight = 0f;
            editText.setMinHeight(DeckTheme.dp(getContext(), 40f));
            editText.setMaxHeight(DeckTheme.dp(getContext(), 84f));
        } else {
            inputRowLp.height = 0;
            inputRowLp.weight = 1f;
            editText.setMinHeight(DeckTheme.dp(getContext(), compact ? 52f : 68f));
            editText.setMaxHeight(DeckTheme.dp(getContext(), 120f));
        }
        ((View) editText.getParent()).setLayoutParams(inputRowLp);
        syncState();
    }

    public void focusInput() {
        editText.requestFocus();
        editText.postDelayed(() -> {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 60);
    }

    public void dismissKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(editText.getWindowToken(), 0);
        }
        editText.clearFocus();
    }

    public void syncState() {
        View toggleParent = (View) togglesRow.getParent();
        toggleParent.setVisibility(compactTyping ? View.GONE : View.VISIBLE);
        compactSendBtn.setVisibility(compactTyping ? View.VISIBLE : View.GONE);
        fullActionRow.setVisibility(compactTyping ? View.GONE : View.VISIBLE);

        ChipViews.styleChip(typeModeChip, !pasteMode, ChipViews.Tone.ACCENT, compact ? 6f : 7f);
        ChipViews.styleChip(pasteModeChip, pasteMode, ChipViews.Tone.INFO, compact ? 6f : 7f);
        restoreClipChip.setVisibility(pasteMode ? View.VISIBLE : View.GONE);
        restoreClipChip.setText(restoreClipboard ? "恢复剪贴板:开" : "恢复剪贴板:关");
        ChipViews.styleChip(restoreClipChip, restoreClipboard, ChipViews.Tone.ACCENT, compact ? 6f : 7f);
        appendEnterChip.setText(appendEnter ? "+回车:开" : "+回车:关");
        ChipViews.styleChip(appendEnterChip, appendEnter, ChipViews.Tone.ACCENT, compact ? 6f : 7f);
        autoClearChip.setText(autoClear ? "清空:开" : "清空:关");
        ChipViews.styleChip(autoClearChip, autoClear, ChipViews.Tone.ACCENT, compact ? 6f : 7f);

        editText.setHint(pasteMode
                ? "支持中文/语音组词与多行代码，点发送通过 Apollo 剪贴板粘贴…"
                : "支持中文/语音组词，点发送通过 UTF-8 直输（适合终端/密码框）…");
        fullSendBtn.setText((pasteMode ? "粘贴发送" : "直输发送") + (appendEnter ? " + ⏎" : ""));
        fullSendBtn.setTypeface(null, Typeface.BOLD);

        rebuildHistory();
    }

    private void submit(String overrideText) {
        String payload = overrideText != null ? overrideText : editText.getText().toString();
        if (payload.isEmpty() && !appendEnter) {
            return;
        }
        dispatcher.sendText(payload, pasteMode, restoreClipboard, appendEnter);
        if (!payload.isEmpty()) {
            history.add(payload);
            rebuildHistory();
        }
        if (overrideText == null && autoClear) {
            editText.setText("");
        }
    }

    private void rebuildHistory() {
        List<String> items = history.items();
        if (compactTyping || items.isEmpty()) {
            historyScroll.setVisibility(View.GONE);
            return;
        }
        historyScroll.setVisibility(View.VISIBLE);
        historyRow.removeAllViews();
        int gap = DeckTheme.dp(getContext(), 6f);
        int maxW = DeckTheme.dp(getContext(), 160f);
        for (int i = 0; i < items.size(); i++) {
            final String item = items.get(i);
            TextView chip = ChipViews.createChip(getContext(), "↺ " + item, true, () -> submit(item));
            chip.setMaxWidth(maxW);
            historyRow.addView(chip, ChipViews.wrapParams(i == items.size() - 1 ? 0 : gap));
        }
        ChipViews.applyOpacityTree(historyRow, opacityPreset);
    }
}
