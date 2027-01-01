package com.limelight.deck.ui.components;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.deck.bridge.DeckSessionBridge;
import com.limelight.deck.core.KeyMap;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.input.DeckInputDispatcher;
import com.limelight.deck.ui.DeckTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * Grouped PC shortcut panel: System & Windows, Navigation & Editing, Terminal & Clipboard, F1–F12,
 * plus one-tap releaseAll anti-stuck-key button.
 */
public final class KeyPanelView extends ScrollView {
    private final List<TextView> sectionLabels = new ArrayList<>();
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public KeyPanelView(Context context, DeckInputDispatcher dispatcher, DeckSessionBridge bridge, boolean compact) {
        super(context);
        setVerticalScrollBarEnabled(false);

        int gap = DeckTheme.dp(context, compact ? 4f : 6f);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, DeckTheme.dp(context, 4f));

        addSection(content, context, "系统与窗口", KeyMap.WINDOWS_SYSTEM_SHORTCUTS, dispatcher, compact, gap);
        addSection(content, context, "显示与串流", KeyMap.DISPLAY_STREAM_SHORTCUTS, dispatcher, compact, gap);
        addSection(content, context, "导航与编辑", KeyMap.NAV_EDIT_KEYS, dispatcher, compact, gap);

        // Terminal & Clipboard section
        addLabel(content, context, "终端与剪贴板", gap);
        WrapLayout termWrap = new WrapLayout(context, gap, gap);
        for (KeyMap.ShortcutDef def : KeyMap.TERMINAL_SHORTCUTS) {
            termWrap.addView(ChipViews.createChip(context, def.label, compact,
                    () -> dispatcher.tapKey(def.vkCode, def.modifiers)));
        }
        termWrap.addView(ChipViews.createChip(context, "从主机复制", compact, bridge::syncClipboardFromHost));
        termWrap.addView(ChipViews.createChip(context, "粘贴到主机", compact, bridge::syncClipboardToHost));
        TextView releaseBtn = ChipViews.createChip(context, "释放卡键", compact, () -> {
            dispatcher.releaseAll();
            bridge.showMessage("已释放所有按键与拖拽锁");
        });
        ChipViews.styleChip(releaseBtn, true, ChipViews.Tone.DANGER, compact ? 6f : 7f);
        termWrap.addView(releaseBtn);
        content.addView(termWrap, sectionLp(gap));

        addSection(content, context, "功能键 F1–F12", KeyMap.FUNCTION_KEYS, dispatcher, compact, gap);

        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addSection(
            LinearLayout parent,
            Context context,
            String title,
            KeyMap.ShortcutDef[] defs,
            DeckInputDispatcher dispatcher,
            boolean compact,
            int gap
    ) {
        addLabel(parent, context, title, gap);
        WrapLayout wrap = new WrapLayout(context, gap, gap);
        for (KeyMap.ShortcutDef def : defs) {
            wrap.addView(ChipViews.createChip(context, def.label, compact,
                    () -> dispatcher.tapKey(def.vkCode, def.modifiers)));
        }
        parent.addView(wrap, sectionLp(gap));
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        boolean useShadow = preset == PanelOpacityPreset.TRANSPARENT;
        for (TextView label : sectionLabels) {
            if (useShadow) {
                label.setShadowLayer(3f, 0f, 1f, 0xCC000000);
            } else {
                label.setShadowLayer(0f, 0f, 0f, 0);
            }
        }
        ChipViews.applyOpacityTree(this, preset);
    }

    private void addLabel(LinearLayout parent, Context context, String title, int gap) {
        TextView tv = new TextView(context);
        tv.setText(title);
        tv.setTextColor(DeckTheme.TEXT_MUTED);
        tv.setTextSize(11f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = gap / 2 + 1;
        sectionLabels.add(tv);
        parent.addView(tv, lp);
    }

    private static LinearLayout.LayoutParams sectionLp(int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = gap + 2;
        return lp;
    }

    /**
     * Minimal zero-dependency wrapping ViewGroup so chips flow cleanly across any phone or tablet width.
     */
    private static final class WrapLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        WrapLayout(Context context, int hGap, int vGap) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getSize(widthMeasureSpec);
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int usableWidth = widthMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : maxWidth;

            int rowWidth = 0;
            int rowHeight = 0;
            int totalHeight = 0;
            int widestRow = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                measureChild(child, widthMeasureSpec, heightMeasureSpec);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (rowWidth > 0 && rowWidth + hGap + cw > usableWidth) {
                    widestRow = Math.max(widestRow, rowWidth);
                    totalHeight += rowHeight + vGap;
                    rowWidth = cw;
                    rowHeight = ch;
                } else {
                    rowWidth = rowWidth == 0 ? cw : rowWidth + hGap + cw;
                    rowHeight = Math.max(rowHeight, ch);
                }
            }
            widestRow = Math.max(widestRow, rowWidth);
            totalHeight += rowHeight;
            setMeasuredDimension(widthMode == MeasureSpec.EXACTLY ? maxWidth : widestRow, totalHeight);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = r - l;
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > maxWidth) {
                    x = 0;
                    y += rowHeight + vGap;
                    rowHeight = 0;
                }
                child.layout(x, y, x + cw, y + ch);
                x += cw + hGap;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }
}
