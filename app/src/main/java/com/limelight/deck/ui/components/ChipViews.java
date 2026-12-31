package com.limelight.deck.ui.components;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.core.ModifierStateMachine;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.ui.DeckTheme;

/**
 * Reusable chip, button, and hold-to-repeat arrow key factories styled for Remote Deck.
 */
public final class ChipViews {
    private static final long REPEAT_INITIAL_DELAY_MS = 360L;
    private static final long REPEAT_INTERVAL_MS = 95L;

    public enum Tone {
        ACCENT,
        WARNING,
        INFO,
        DANGER
    }

    private static final class ChipStyle {
        enum Kind {
            STANDARD,
            MODIFIER,
            REPEAT
        }

        final Kind kind;
        final boolean active;
        final Tone tone;
        final float radiusDp;
        final String baseLabel;
        final ModifierStateMachine.Mode mode;
        final boolean compact;
        final PanelOpacityPreset preset;

        private ChipStyle(
                Kind kind,
                boolean active,
                Tone tone,
                float radiusDp,
                String baseLabel,
                ModifierStateMachine.Mode mode,
                boolean compact,
                PanelOpacityPreset preset
        ) {
            this.kind = kind;
            this.active = active;
            this.tone = tone;
            this.radiusDp = radiusDp;
            this.baseLabel = baseLabel;
            this.mode = mode;
            this.compact = compact;
            this.preset = preset;
        }

        static ChipStyle standard(boolean active, Tone tone, float radiusDp, PanelOpacityPreset preset) {
            return new ChipStyle(Kind.STANDARD, active, tone, radiusDp, null, null, false, preset);
        }

        static ChipStyle modifier(String baseLabel, ModifierStateMachine.Mode mode, boolean compact, PanelOpacityPreset preset) {
            return new ChipStyle(Kind.MODIFIER, false, null, compact ? 6f : 7f, baseLabel, mode, compact, preset);
        }

        static ChipStyle repeat(boolean active, float radiusDp, PanelOpacityPreset preset) {
            return new ChipStyle(Kind.REPEAT, active, Tone.ACCENT, radiusDp, null, null, false, preset);
        }

        ChipStyle withPreset(PanelOpacityPreset nextPreset) {
            return new ChipStyle(kind, active, tone, radiusDp, baseLabel, mode, compact, nextPreset);
        }
    }

    private ChipViews() {
    }

    public static TextView createChip(Context context, String label, boolean compact, Runnable onClick) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(compact ? 11f : 12f);
        int ph = DeckTheme.dp(context, compact ? 7f : 10f);
        int pv = DeckTheme.dp(context, compact ? 5f : 6f);
        tv.setPadding(ph, pv, ph, pv);
        tv.setMinimumHeight(DeckTheme.dp(context, compact ? 28f : 32f));
        styleChip(tv, false, Tone.ACCENT, compact ? 6f : 7f);
        if (onClick != null) {
            tv.setOnClickListener(v -> onClick.run());
        }
        return tv;
    }

    public static void styleChip(TextView tv, boolean active, Tone tone, float radiusDp) {
        Tone safeTone = tone != null ? tone : Tone.ACCENT;
        PanelOpacityPreset preset = currentPreset(tv);
        tv.setTag(ChipStyle.standard(active, safeTone, radiusDp, preset));
        renderStandardChip(tv, active, safeTone, radiusDp, preset);
    }

    public static void styleModifierChip(TextView tv, String baseLabel, ModifierStateMachine.Mode mode, boolean compact) {
        ModifierStateMachine.Mode safeMode = mode != null ? mode : ModifierStateMachine.Mode.OFF;
        PanelOpacityPreset preset = currentPreset(tv);
        tv.setTag(ChipStyle.modifier(baseLabel, safeMode, compact, preset));
        renderModifierChip(tv, baseLabel, safeMode, compact, preset);
    }

    /**
     * Recursively re-renders all tagged chip/button TextViews under root using the given opacity preset.
     */
    public static void applyOpacityTree(View root, PanelOpacityPreset preset) {
        if (root == null || preset == null) {
            return;
        }
        if (root instanceof TextView) {
            Object tag = root.getTag();
            if (tag instanceof ChipStyle) {
                TextView tv = (TextView) root;
                ChipStyle updated = ((ChipStyle) tag).withPreset(preset);
                tv.setTag(updated);
                renderByStyle(tv, updated);
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyOpacityTree(group.getChildAt(i), preset);
            }
        }
    }

    public static TextView createDeckButton(Context context, String label, boolean compact, Runnable onClick) {
        TextView tv = createChip(context, label, compact, onClick);
        int pv = DeckTheme.dp(context, compact ? 6f : 8f);
        tv.setPadding(DeckTheme.dp(context, compact ? 5f : 6f), pv, DeckTheme.dp(context, compact ? 5f : 6f), pv);
        tv.setMinimumHeight(DeckTheme.dp(context, compact ? 32f : 38f));
        styleChip(tv, false, Tone.ACCENT, compact ? 6f : 8f);
        return tv;
    }

    public static LinearLayout.LayoutParams weightedParams(float weight, int marginEndPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        lp.setMarginEnd(marginEndPx);
        return lp;
    }

    public static LinearLayout.LayoutParams wrapParams(int marginEndPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMarginEnd(marginEndPx);
        return lp;
    }

    /**
     * Arrow / backspace key supporting hold-to-repeat (360ms delay, 95ms repeat interval).
     */
    public static TextView createRepeatKeyButton(
            Context context,
            String label,
            int widthDp,
            int heightDp,
            float textSizeSp,
            Runnable onFire
    ) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(textSizeSp);
        tv.setLayoutParams(new LinearLayout.LayoutParams(DeckTheme.dp(context, widthDp), DeckTheme.dp(context, heightDp)));
        styleRepeatKey(tv, false, 8f, PanelOpacityPreset.OPAQUE);

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable repeatRunnable = new Runnable() {
            @Override
            public void run() {
                onFire.run();
                handler.postDelayed(this, REPEAT_INTERVAL_MS);
            }
        };

        tv.setOnTouchListener((View v, MotionEvent event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    styleRepeatKey(tv, true, 8f, currentPreset(tv));
                    handler.removeCallbacks(repeatRunnable);
                    onFire.run();
                    handler.postDelayed(repeatRunnable, REPEAT_INITIAL_DELAY_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(repeatRunnable);
                    styleRepeatKey(tv, false, 8f, currentPreset(tv));
                    return true;
                default:
                    return false;
            }
        });

        tv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                handler.removeCallbacks(repeatRunnable);
            }
        });

        return tv;
    }

    private static void styleRepeatKey(TextView tv, boolean active, float radiusDp, PanelOpacityPreset preset) {
        PanelOpacityPreset safePreset = preset != null ? preset : PanelOpacityPreset.OPAQUE;
        tv.setTag(ChipStyle.repeat(active, radiusDp, safePreset));
        renderRepeatKey(tv, active, radiusDp, safePreset);
    }

    private static void renderByStyle(TextView tv, ChipStyle style) {
        switch (style.kind) {
            case MODIFIER:
                renderModifierChip(tv, style.baseLabel, style.mode, style.compact, style.preset);
                break;
            case REPEAT:
                renderRepeatKey(tv, style.active, style.radiusDp, style.preset);
                break;
            case STANDARD:
            default:
                renderStandardChip(tv, style.active, style.tone, style.radiusDp, style.preset);
                break;
        }
    }

    private static void renderStandardChip(
            TextView tv,
            boolean active,
            Tone tone,
            float radiusDp,
            PanelOpacityPreset preset
    ) {
        int bg = DeckTheme.SURFACE_2;
        int stroke = DeckTheme.BORDER;
        int fg = DeckTheme.TEXT_PRIMARY;
        float fillAlpha = preset.chipBgAlpha;
        float strokeAlpha = preset.strokeAlpha;
        if (active) {
            fillAlpha = Math.max(0.76f, preset.chipBgAlpha);
            strokeAlpha = Math.max(0.86f, preset.strokeAlpha);
            switch (tone) {
                case WARNING:
                    bg = DeckTheme.WARNING;
                    stroke = DeckTheme.WARNING;
                    fg = DeckTheme.WARNING_FG;
                    break;
                case INFO:
                    bg = DeckTheme.INFO;
                    stroke = DeckTheme.INFO;
                    fg = DeckTheme.INFO_FG;
                    break;
                case DANGER:
                    bg = DeckTheme.DANGER;
                    stroke = DeckTheme.DANGER;
                    fg = ColorWhite();
                    break;
                default:
                    bg = DeckTheme.ACCENT;
                    stroke = DeckTheme.ACCENT;
                    fg = DeckTheme.ACCENT_FG;
                    break;
            }
        }
        tv.setBackground(DeckTheme.roundedRect(tv.getContext(), bg, stroke, fillAlpha, strokeAlpha, radiusDp, 1f));
        tv.setTextColor(fg);
        tv.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        if (active && tone == Tone.WARNING) {
            tv.setShadowLayer(0f, 0f, 0f, 0);
        } else {
            applyTextShadow(tv, preset);
        }
    }

    private static void renderModifierChip(
            TextView tv,
            String baseLabel,
            ModifierStateMachine.Mode mode,
            boolean compact,
            PanelOpacityPreset preset
    ) {
        float radiusDp = compact ? 6f : 7f;
        if (mode == ModifierStateMachine.Mode.LOCKED) {
            tv.setText(baseLabel + " ●");
            tv.setBackground(DeckTheme.roundedRect(
                    tv.getContext(),
                    DeckTheme.ACCENT,
                    DeckTheme.ACCENT,
                    Math.max(0.78f, preset.chipBgAlpha),
                    Math.max(0.88f, preset.strokeAlpha),
                    radiusDp,
                    1f
            ));
            tv.setTextColor(DeckTheme.ACCENT_FG);
            tv.setTypeface(null, Typeface.BOLD);
        } else if (mode == ModifierStateMachine.Mode.ONESHOT) {
            tv.setText(baseLabel + " ·");
            tv.setBackground(DeckTheme.roundedRect(
                    tv.getContext(),
                    DeckTheme.SURFACE_1,
                    DeckTheme.ACCENT,
                    preset.chipBgAlpha,
                    Math.max(0.85f, preset.strokeAlpha),
                    radiusDp,
                    1.2f
            ));
            tv.setTextColor(DeckTheme.ACCENT);
            tv.setTypeface(null, Typeface.BOLD);
        } else {
            tv.setText(baseLabel);
            tv.setBackground(DeckTheme.roundedRect(
                    tv.getContext(),
                    DeckTheme.SURFACE_2,
                    DeckTheme.BORDER,
                    preset.chipBgAlpha,
                    preset.strokeAlpha,
                    radiusDp,
                    1f
            ));
            tv.setTextColor(DeckTheme.TEXT_PRIMARY);
            tv.setTypeface(null, Typeface.NORMAL);
        }
        applyTextShadow(tv, preset);
    }

    private static void renderRepeatKey(TextView tv, boolean active, float radiusDp, PanelOpacityPreset preset) {
        int bg = active ? DeckTheme.ACCENT : DeckTheme.SURFACE_2;
        int stroke = active ? DeckTheme.ACCENT : DeckTheme.BORDER;
        float fillAlpha = active ? Math.max(0.78f, preset.chipBgAlpha) : preset.chipBgAlpha;
        float strokeAlpha = active ? Math.max(0.88f, preset.strokeAlpha) : preset.strokeAlpha;
        tv.setBackground(DeckTheme.roundedRect(tv.getContext(), bg, stroke, fillAlpha, strokeAlpha, radiusDp, 1f));
        tv.setTextColor(active ? DeckTheme.ACCENT_FG : DeckTheme.TEXT_PRIMARY);
        tv.setTypeface(null, Typeface.BOLD);
        applyTextShadow(tv, preset);
    }

    private static PanelOpacityPreset currentPreset(View tv) {
        Object tag = tv.getTag();
        if (tag instanceof ChipStyle && ((ChipStyle) tag).preset != null) {
            return ((ChipStyle) tag).preset;
        }
        return PanelOpacityPreset.OPAQUE;
    }

    private static void applyTextShadow(TextView tv, PanelOpacityPreset preset) {
        if (preset == PanelOpacityPreset.TRANSPARENT) {
            tv.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        } else {
            tv.setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    private static int ColorWhite() {
        return 0xFFFFFFFF;
    }
}
