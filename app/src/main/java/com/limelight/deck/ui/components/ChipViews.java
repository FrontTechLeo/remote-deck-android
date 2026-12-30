package com.limelight.deck.ui.components;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.deck.core.ModifierStateMachine;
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
        int bg = DeckTheme.SURFACE_2;
        int stroke = DeckTheme.BORDER;
        int fg = DeckTheme.TEXT_PRIMARY;
        if (active) {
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
        tv.setBackground(DeckTheme.roundedRect(tv.getContext(), bg, stroke, radiusDp, 1f));
        tv.setTextColor(fg);
        tv.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    public static void styleModifierChip(TextView tv, String baseLabel, ModifierStateMachine.Mode mode, boolean compact) {
        if (mode == ModifierStateMachine.Mode.LOCKED) {
            tv.setText(baseLabel + " ●");
            tv.setBackground(DeckTheme.roundedRect(tv.getContext(), DeckTheme.ACCENT, DeckTheme.ACCENT, compact ? 6f : 7f, 1f));
            tv.setTextColor(DeckTheme.ACCENT_FG);
            tv.setTypeface(null, Typeface.BOLD);
        } else if (mode == ModifierStateMachine.Mode.ONESHOT) {
            tv.setText(baseLabel + " ·");
            tv.setBackground(DeckTheme.roundedRect(tv.getContext(), DeckTheme.SURFACE_1, DeckTheme.ACCENT, compact ? 6f : 7f, 1.2f));
            tv.setTextColor(DeckTheme.ACCENT);
            tv.setTypeface(null, Typeface.BOLD);
        } else {
            tv.setText(baseLabel);
            tv.setBackground(DeckTheme.roundedRect(tv.getContext(), DeckTheme.SURFACE_2, DeckTheme.BORDER, compact ? 6f : 7f, 1f));
            tv.setTextColor(DeckTheme.TEXT_PRIMARY);
            tv.setTypeface(null, Typeface.NORMAL);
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
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(DeckTheme.TEXT_PRIMARY);
        tv.setBackground(DeckTheme.roundedRect(context, DeckTheme.SURFACE_2, DeckTheme.BORDER, 8f, 1f));
        tv.setLayoutParams(new LinearLayout.LayoutParams(DeckTheme.dp(context, widthDp), DeckTheme.dp(context, heightDp)));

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
                    v.setBackground(DeckTheme.roundedRect(context, DeckTheme.ACCENT, DeckTheme.ACCENT, 8f, 1f));
                    handler.removeCallbacks(repeatRunnable);
                    onFire.run();
                    handler.postDelayed(repeatRunnable, REPEAT_INITIAL_DELAY_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(repeatRunnable);
                    v.setBackground(DeckTheme.roundedRect(context, DeckTheme.SURFACE_2, DeckTheme.BORDER, 8f, 1f));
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

    private static int ColorWhite() {
        return 0xFFFFFFFF;
    }
}
