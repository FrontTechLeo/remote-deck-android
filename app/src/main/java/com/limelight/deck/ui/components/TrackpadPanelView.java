package com.limelight.deck.ui.components;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SensitivityPreset;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.input.TrackpadController;
import com.limelight.deck.ui.DeckTheme;

import java.util.EnumMap;

/**
 * High-refresh trackpad panel with:
 * - Large relative trackpad surface consuming 120Hz historical samples
 * - Right-side independent vertical scroll strip
 * - Toggleable bottom horizontal scroll strip
 * - Quick bar (speed preset picker, natural scroll toggle, double click, select all, copy, paste)
 */
public final class TrackpadPanelView extends LinearLayout {
    private final DeckInputDispatcher dispatcher;
    private final DeckSessionBridge bridge;
    private final boolean compact;
    private final float density;

    private final TextView padHint;
    private final FrameLayout padSurface;
    private final TextView vStrip;
    private final TextView hStrip;
    private final LinearLayout speedPickerRow;
    private final TextView speedPickerLabel;
    private final TextView speedChip;
    private final TextView hScrollChip;
    private final TextView naturalChip;
    private final EnumMap<SensitivityPreset, TextView> presetChips = new EnumMap<>(SensitivityPreset.class);

    private boolean speedPickerOpen = false;
    private boolean showHScroll = false;
    private boolean tempDragging = false;
    private Runnable onPrefsChanged;
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public TrackpadPanelView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            boolean initialShowHScroll,
            boolean compact
    ) {
        super(context);
        this.dispatcher = dispatcher;
        this.bridge = bridge;
        this.showHScroll = initialShowHScroll;
        this.compact = compact;
        this.density = context.getResources().getDisplayMetrics().density;

        setOrientation(VERTICAL);
        int gap = DeckTheme.dp(context, compact ? 4f : 6f);

        // Main area: trackpad + vertical scroll strip
        LinearLayout mainRow = new LinearLayout(context);
        mainRow.setOrientation(HORIZONTAL);
        LinearLayout.LayoutParams mainLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        mainLp.bottomMargin = gap;

        padSurface = new FrameLayout(context);
        padSurface.setBackground(DeckTheme.roundedRect(context, DeckTheme.SURFACE_PAD, DeckTheme.BORDER, 10f, 1f));
        padSurface.setMinimumHeight(DeckTheme.dp(context, 100f));

        padHint = new TextView(context);
        padHint.setGravity(Gravity.CENTER);
        padHint.setTextColor(DeckTheme.TEXT_MUTED);
        padHint.setTextSize(11f);
        padHint.setText("单指移动/轻点 · 双击拖选 · 双指右键/滚轮");
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        padSurface.addView(padHint, hintLp);

        TrackpadController trackpadController = new TrackpadController(
                dispatcher,
                density,
                () -> {
                    int w = bridge.getState().videoWidth;
                    return w > 0 ? w : 1920;
                }
        );
        trackpadController.setTempDragListener(dragging -> {
            tempDragging = dragging;
            updateHintAndBorder();
        });
        padSurface.setOnTouchListener(trackpadController);

        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        padLp.setMarginEnd(gap);
        mainRow.addView(padSurface, padLp);

        // Right-side independent vertical scroll strip
        vStrip = new TextView(context);
        vStrip.setText("↕\n滚\n轮");
        vStrip.setGravity(Gravity.CENTER);
        vStrip.setTextSize(10f);
        vStrip.setTextColor(DeckTheme.TEXT_MUTED);
        vStrip.setBackground(DeckTheme.roundedRect(
                context, DeckTheme.SURFACE_1, DeckTheme.BORDER,
                opacityPreset.inputBgAlpha, opacityPreset.strokeAlpha, 8f, 1f));
        attachScrollStripListener(vStrip, false);
        mainRow.addView(vStrip, new LinearLayout.LayoutParams(DeckTheme.dp(context, compact ? 28f : 34f), LayoutParams.MATCH_PARENT));
        addView(mainRow, mainLp);

        // Optional bottom horizontal scroll strip
        hStrip = new TextView(context);
        hStrip.setText("↔ 横向滚动");
        hStrip.setGravity(Gravity.CENTER);
        hStrip.setTextSize(10f);
        hStrip.setTextColor(DeckTheme.TEXT_MUTED);
        hStrip.setBackground(DeckTheme.roundedRect(
                context, DeckTheme.SURFACE_1, DeckTheme.BORDER,
                opacityPreset.inputBgAlpha, opacityPreset.strokeAlpha, 7f, 1f));
        attachScrollStripListener(hStrip, true);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, DeckTheme.dp(context, 28f));
        hLp.bottomMargin = gap;
        hStrip.setVisibility(showHScroll ? View.VISIBLE : View.GONE);
        addView(hStrip, hLp);

        // Expandable sensitivity picker row
        speedPickerRow = new LinearLayout(context);
        speedPickerRow.setOrientation(HORIZONTAL);
        speedPickerRow.setGravity(Gravity.CENTER_VERTICAL);
        speedPickerRow.setBackground(DeckTheme.roundedRect(
                context, DeckTheme.SURFACE_1, DeckTheme.BORDER,
                opacityPreset.inputBgAlpha, opacityPreset.strokeAlpha, 8f, 1f));
        int sp = DeckTheme.dp(context, 5f);
        speedPickerRow.setPadding(sp, sp, sp, sp);
        speedPickerLabel = new TextView(context);
        speedPickerLabel.setText("灵敏度");
        speedPickerLabel.setTextColor(DeckTheme.TEXT_MUTED);
        speedPickerLabel.setTextSize(11f);
        speedPickerRow.addView(speedPickerLabel, ChipViews.wrapParams(gap));

        for (SensitivityPreset preset : SensitivityPreset.values()) {
            TextView pChip = ChipViews.createChip(context, preset.label, true, () -> {
                dispatcher.setSensitivity(preset);
                speedPickerOpen = false;
                syncState();
                notifyPrefsChanged();
            });
            presetChips.put(preset, pChip);
            speedPickerRow.addView(pChip, ChipViews.weightedParams(1f, preset == SensitivityPreset.TURBO ? 0 : gap));
        }
        LinearLayout.LayoutParams pickerLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        pickerLp.bottomMargin = gap;
        speedPickerRow.setVisibility(View.GONE);
        addView(speedPickerRow, pickerLp);

        // Quick action bar
        HorizontalScrollView quickScroll = new HorizontalScrollView(context);
        quickScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(context);
        quickRow.setOrientation(HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);

        speedChip = ChipViews.createChip(context, "", compact, () -> {
            speedPickerOpen = !speedPickerOpen;
            syncState();
        });
        hScrollChip = ChipViews.createChip(context, "", compact, () -> {
            showHScroll = !showHScroll;
            hStrip.setVisibility(showHScroll ? View.VISIBLE : View.GONE);
            syncState();
            notifyPrefsChanged();
        });
        naturalChip = ChipViews.createChip(context, "", compact, () -> {
            dispatcher.setNaturalScroll(!dispatcher.isNaturalScroll());
            syncState();
            notifyPrefsChanged();
        });

        quickRow.addView(speedChip, ChipViews.wrapParams(gap));
        quickRow.addView(hScrollChip, ChipViews.wrapParams(gap));
        quickRow.addView(naturalChip, ChipViews.wrapParams(gap));
        quickRow.addView(ChipViews.createChip(context, "双击", compact,
                () -> dispatcher.clickMouse(DeckSessionBridge.MouseButton.LEFT, 2)), ChipViews.wrapParams(gap));
        quickRow.addView(ChipViews.createChip(context, "全选", compact,
                () -> dispatcher.tapKey(KeyMap.VK_A, ModifierStateMachine.Modifier.CTRL)), ChipViews.wrapParams(gap));
        quickRow.addView(ChipViews.createChip(context, "复制", compact, () -> {
            dispatcher.tapKey(KeyMap.VK_C, ModifierStateMachine.Modifier.CTRL);
            bridge.syncClipboardFromHost();
        }), ChipViews.wrapParams(gap));
        quickRow.addView(ChipViews.createChip(context, "粘贴", compact,
                () -> dispatcher.tapKey(KeyMap.VK_V, ModifierStateMachine.Modifier.CTRL)), ChipViews.wrapParams(0));

        quickScroll.addView(quickRow, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(quickScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        syncState();
    }

    public boolean isShowHorizontalScroll() {
        return showHScroll;
    }

    public void setOnPrefsChanged(Runnable onPrefsChanged) {
        this.onPrefsChanged = onPrefsChanged;
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        vStrip.setBackground(DeckTheme.roundedRect(
                getContext(), DeckTheme.SURFACE_1, DeckTheme.BORDER,
                preset.inputBgAlpha, preset.strokeAlpha, 8f, 1f));
        hStrip.setBackground(DeckTheme.roundedRect(
                getContext(), DeckTheme.SURFACE_1, DeckTheme.BORDER,
                preset.inputBgAlpha, preset.strokeAlpha, 7f, 1f));
        speedPickerRow.setBackground(DeckTheme.roundedRect(
                getContext(), DeckTheme.SURFACE_1, DeckTheme.BORDER,
                preset.inputBgAlpha, preset.strokeAlpha, 8f, 1f));
        updateHintAndBorder();
        if (preset == PanelOpacityPreset.TRANSPARENT) {
            padHint.setShadowLayer(3f, 0f, 1f, 0xCC000000);
            vStrip.setShadowLayer(3f, 0f, 1f, 0xCC000000);
            hStrip.setShadowLayer(3f, 0f, 1f, 0xCC000000);
            speedPickerLabel.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        } else {
            padHint.setShadowLayer(0f, 0f, 0f, 0);
            vStrip.setShadowLayer(0f, 0f, 0f, 0);
            hStrip.setShadowLayer(0f, 0f, 0f, 0);
            speedPickerLabel.setShadowLayer(0f, 0f, 0f, 0);
        }
        ChipViews.applyOpacityTree(this, preset);
    }

    public void syncState() {
        SensitivityPreset cur = dispatcher.getSensitivity();
        speedChip.setText("速度:" + cur.label + " ▾");
        ChipViews.styleChip(speedChip, speedPickerOpen, ChipViews.Tone.ACCENT, compact ? 6f : 7f);
        speedPickerRow.setVisibility(speedPickerOpen ? View.VISIBLE : View.GONE);

        for (SensitivityPreset p : SensitivityPreset.values()) {
            TextView c = presetChips.get(p);
            if (c != null) {
                ChipViews.styleChip(c, p == cur, ChipViews.Tone.ACCENT, 6f);
            }
        }

        hScrollChip.setText(showHScroll ? "隐藏横滚" : "横滚");
        ChipViews.styleChip(hScrollChip, showHScroll, ChipViews.Tone.ACCENT, compact ? 6f : 7f);

        naturalChip.setText(dispatcher.isNaturalScroll() ? "自然滚动" : "传统滚动");
        ChipViews.styleChip(naturalChip, false, ChipViews.Tone.ACCENT, compact ? 6f : 7f);

        updateHintAndBorder();
    }

    private void updateHintAndBorder() {
        int borderColor;
        float borderAlpha;
        float borderWidth;
        if (dispatcher.isDragLocked() || tempDragging) {
            borderColor = DeckTheme.WARNING;
            borderAlpha = Math.max(0.85f, opacityPreset.strokeAlpha);
            borderWidth = 1.5f;
            padHint.setText(dispatcher.isDragLocked() ? "拖拽锁已开启 · 可抬手连续拖选" : "正在拖拽选区…");
            padHint.setTextColor(DeckTheme.WARNING);
        } else if (dispatcher.isPrecision()) {
            borderColor = DeckTheme.INFO;
            borderAlpha = Math.max(0.85f, opacityPreset.strokeAlpha);
            borderWidth = 1.5f;
            padHint.setText("🎯 微调模式 · 线性慢速精准定位");
            padHint.setTextColor(DeckTheme.INFO);
        } else {
            borderColor = DeckTheme.BORDER;
            borderAlpha = opacityPreset.strokeAlpha;
            borderWidth = 1f;
            padHint.setText("单指移动/轻点 · 双击拖选 · 双指右键/滚轮");
            padHint.setTextColor(DeckTheme.TEXT_MUTED);
        }
        padSurface.setBackground(DeckTheme.roundedRect(
                getContext(),
                DeckTheme.SURFACE_PAD,
                borderColor,
                opacityPreset.padBgAlpha,
                borderAlpha,
                10f,
                borderWidth
        ));
    }

    private void attachScrollStripListener(View strip, boolean horizontal) {
        final float[] last = new float[1];
        final float radiusDp = horizontal ? 7f : 8f;
        strip.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    v.requestUnbufferedDispatch(event);
                    last[0] = horizontal ? event.getX() : event.getY();
                    v.setBackground(DeckTheme.roundedRect(
                            getContext(),
                            DeckTheme.SURFACE_2,
                            DeckTheme.ACCENT,
                            Math.max(0.65f, opacityPreset.chipBgAlpha),
                            Math.max(0.85f, opacityPreset.strokeAlpha),
                            radiusDp,
                            1f
                    ));
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int hist = event.getHistorySize();
                    for (int h = 0; h < hist; h++) {
                        float pos = horizontal ? event.getHistoricalX(h) : event.getHistoricalY(h);
                        float dDp = (pos - last[0]) / density;
                        last[0] = pos;
                        if (horizontal) {
                            dispatcher.scrollStrip(dDp, 0);
                        } else {
                            dispatcher.scrollStrip(0, dDp);
                        }
                    }
                    float cur = horizontal ? event.getX() : event.getY();
                    float dDp = (cur - last[0]) / density;
                    last[0] = cur;
                    if (horizontal) {
                        dispatcher.scrollStrip(dDp, 0);
                    } else {
                        dispatcher.scrollStrip(0, dDp);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setBackground(DeckTheme.roundedRect(
                            getContext(),
                            DeckTheme.SURFACE_1,
                            DeckTheme.BORDER,
                            opacityPreset.inputBgAlpha,
                            opacityPreset.strokeAlpha,
                            radiusDp,
                            1f
                    ));
                    return true;
                default:
                    return false;
            }
        });
    }

    private void notifyPrefsChanged() {
        if (onPrefsChanged != null) {
            onPrefsChanged.run();
        }
    }
}
