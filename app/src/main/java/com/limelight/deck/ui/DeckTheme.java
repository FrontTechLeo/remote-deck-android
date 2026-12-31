package com.limelight.deck.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;

/**
 * Shared dark palette and drawable helpers matching Artemis's #1A1A1A aesthetic.
 */
public final class DeckTheme {
    public static final int SURFACE_0 = Color.parseColor("#111318");
    public static final int SURFACE_1 = Color.parseColor("#1A1D24");
    public static final int SURFACE_2 = Color.parseColor("#252A34");
    public static final int SURFACE_PAD = Color.parseColor("#151921");
    public static final int BORDER = Color.parseColor("#353C4A");
    public static final int TEXT_PRIMARY = Color.parseColor("#F1F5F9");
    public static final int TEXT_MUTED = Color.parseColor("#94A3B8");
    public static final int ACCENT = Color.parseColor("#3B82F6");
    public static final int ACCENT_FG = Color.WHITE;
    public static final int WARNING = Color.parseColor("#F59E0B");
    public static final int WARNING_FG = Color.parseColor("#111827");
    public static final int INFO = Color.parseColor("#0891B2");
    public static final int INFO_FG = Color.WHITE;
    public static final int DANGER = Color.parseColor("#EF4444");
    public static final int OVERLAY_BG = Color.parseColor("#D9111318");
    public static final int PILL_BG = Color.parseColor("#CC1A1D24");

    private DeckTheme() {
    }

    public static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        ));
    }

    public static int withAlpha(int color, float alpha) {
        float clamped = Math.max(0f, Math.min(1f, Float.isFinite(alpha) ? alpha : 1f));
        int a = Math.round(clamped * 255f);
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    public static GradientDrawable roundedRect(Context context, int fillColor, int strokeColor, float radiusDp, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(dp(context, radiusDp));
        if (strokeDp > 0f) {
            d.setStroke(Math.max(1, dp(context, strokeDp)), strokeColor);
        }
        return d;
    }

    public static GradientDrawable roundedRect(
            Context context,
            int fillColor,
            int strokeColor,
            float fillAlpha,
            float strokeAlpha,
            float radiusDp,
            float strokeDp
    ) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(withAlpha(fillColor, fillAlpha));
        d.setCornerRadius(dp(context, radiusDp));
        if (strokeDp > 0f) {
            d.setStroke(Math.max(1, dp(context, strokeDp)), withAlpha(strokeColor, strokeAlpha));
        }
        return d;
    }
}
