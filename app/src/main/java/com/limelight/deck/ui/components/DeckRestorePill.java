package com.limelight.deck.ui.components;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.TextView;

import com.limelight.deck.ui.DeckTheme;

/**
 * Compact floating pill shown in classic Artemis UI so users can return to Remote Deck
 * with a single tap or drag it out of the way to any corner.
 */
public final class DeckRestorePill extends FloatingDragHelper.DraggableLinearLayout {
    private static final float REST_ALPHA = 0.58f;
    private static final float ACTIVE_ALPHA = 1.00f;

    public DeckRestorePill(
            Context context,
            int marginPx,
            Runnable onRestore,
            FloatingDragHelper.IntSupplier bottomInsetSupplier,
            FloatingDragHelper.PositionListener onSaved
    ) {
        super(context, marginPx, bottomInsetSupplier, onSaved);

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setAlpha(REST_ALPHA);
        setBackground(DeckTheme.roundedRect(
                context,
                DeckTheme.SURFACE_1,
                DeckTheme.ACCENT,
                0.72f,
                0.85f,
                18f,
                1f
        ));
        setPadding(
                DeckTheme.dp(context, 8f),
                DeckTheme.dp(context, 6f),
                DeckTheme.dp(context, 12f),
                DeckTheme.dp(context, 6f)
        );
        setContentDescription("切回 Remote Deck 快捷操作面板");

        TextView grip = FloatingDragHelper.createDragGrip(context);
        grip.setPadding(grip.getPaddingLeft(), grip.getPaddingTop(), DeckTheme.dp(context, 4f), grip.getPaddingBottom());
        addView(grip, ChipViews.wrapParams(0));

        TextView label = new TextView(context);
        label.setText("快捷面板");
        label.setTextColor(DeckTheme.TEXT_PRIMARY);
        label.setTextSize(12f);
        label.setTypeface(null, Typeface.BOLD);
        label.setSingleLine(true);
        addView(label, ChipViews.wrapParams(0));

        setOnClickListener(v -> {
            if (onRestore != null) {
                onRestore.run();
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            setAlpha(ACTIVE_ALPHA);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            setAlpha(REST_ALPHA);
        }
        return super.dispatchTouchEvent(ev);
    }
}
