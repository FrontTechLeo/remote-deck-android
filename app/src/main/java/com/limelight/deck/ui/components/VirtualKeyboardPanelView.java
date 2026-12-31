package com.limelight.deck.ui.components;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Pure touch 26-key virtual keyboard ported from paseo-remote-deck/client/virtual-keyboard.tsx.
 * Never mounts an EditText, so the Android soft keyboard never opens.
 * Every key emits physical Windows VK_* codes so the remote host's own IME handles composition.
 */
public final class VirtualKeyboardPanelView extends LinearLayout {
    private static final long REPEAT_INITIAL_DELAY_MS = 360L;
    private static final long REPEAT_INTERVAL_MS = 85L;

    private static final class KeyDef {
        final String label;
        final int vkCode;
        final boolean shift;
        final float weight;
        final boolean subtle;
        final boolean repeat;

        KeyDef(String label, int vkCode, boolean shift, float weight, boolean subtle, boolean repeat) {
            this.label = label;
            this.vkCode = vkCode;
            this.shift = shift;
            this.weight = weight;
            this.subtle = subtle;
            this.repeat = repeat;
        }

        static KeyDef plain(String label, int vkCode) {
            return new KeyDef(label, vkCode, false, 1f, false, false);
        }

        static KeyDef shifted(String label, int vkCode) {
            return new KeyDef(label, vkCode, true, 1f, false, false);
        }
    }

    private static final char[] LETTER_ROW_1 = { 'Q', 'W', 'E', 'R', 'T', 'Y', 'U', 'I', 'O', 'P' };
    private static final char[] LETTER_ROW_2 = { 'A', 'S', 'D', 'F', 'G', 'H', 'J', 'K', 'L' };
    private static final char[] LETTER_ROW_3 = { 'Z', 'X', 'C', 'V', 'B', 'N', 'M' };

    private static final KeyDef[] DIGIT_ROW = {
            KeyDef.plain("1", KeyMap.VK_1),
            KeyDef.plain("2", KeyMap.VK_2),
            KeyDef.plain("3", KeyMap.VK_3),
            KeyDef.plain("4", KeyMap.VK_4),
            KeyDef.plain("5", KeyMap.VK_5),
            KeyDef.plain("6", KeyMap.VK_6),
            KeyDef.plain("7", KeyMap.VK_7),
            KeyDef.plain("8", KeyMap.VK_8),
            KeyDef.plain("9", KeyMap.VK_9),
            KeyDef.plain("0", KeyMap.VK_0),
    };

    private static final KeyDef[] SYMBOL_ROW_1 = {
            KeyDef.shifted("!", KeyMap.VK_1),
            KeyDef.shifted("@", KeyMap.VK_2),
            KeyDef.shifted("#", KeyMap.VK_3),
            KeyDef.shifted("$", KeyMap.VK_4),
            KeyDef.shifted("%", KeyMap.VK_5),
            KeyDef.shifted("^", KeyMap.VK_6),
            KeyDef.shifted("&", KeyMap.VK_7),
            KeyDef.shifted("*", KeyMap.VK_8),
            KeyDef.shifted("(", KeyMap.VK_9),
            KeyDef.shifted(")", KeyMap.VK_0),
    };

    private static final KeyDef[] SYMBOL_ROW_2 = {
            KeyDef.plain("-", KeyMap.VK_OEM_MINUS),
            KeyDef.shifted("_", KeyMap.VK_OEM_MINUS),
            KeyDef.plain("=", KeyMap.VK_OEM_PLUS),
            KeyDef.shifted("+", KeyMap.VK_OEM_PLUS),
            KeyDef.plain("[", KeyMap.VK_OEM_4),
            KeyDef.plain("]", KeyMap.VK_OEM_6),
            KeyDef.shifted("{", KeyMap.VK_OEM_4),
            KeyDef.shifted("}", KeyMap.VK_OEM_6),
            KeyDef.plain("\\", KeyMap.VK_OEM_5),
            KeyDef.shifted("|", KeyMap.VK_OEM_5),
    };

    private static final KeyDef[] SYMBOL_ROW_3 = {
            KeyDef.plain(";", KeyMap.VK_OEM_1),
            KeyDef.shifted(":", KeyMap.VK_OEM_1),
            KeyDef.plain("'", KeyMap.VK_OEM_7),
            KeyDef.shifted("\"", KeyMap.VK_OEM_7),
            KeyDef.plain(",", KeyMap.VK_OEM_COMMA),
            KeyDef.plain(".", KeyMap.VK_OEM_PERIOD),
            KeyDef.shifted("<", KeyMap.VK_OEM_COMMA),
            KeyDef.shifted(">", KeyMap.VK_OEM_PERIOD),
            KeyDef.plain("/", KeyMap.VK_OEM_2),
            KeyDef.shifted("?", KeyMap.VK_OEM_2),
    };

    private static final KeyDef[] SYMBOL_ROW_4 = {
            KeyDef.plain("`", KeyMap.VK_OEM_3),
            KeyDef.shifted("~", KeyMap.VK_OEM_3),
            new KeyDef("Home", KeyMap.VK_HOME, false, 1.2f, true, false),
            new KeyDef("End", KeyMap.VK_END, false, 1.1f, true, false),
            new KeyDef("Del", KeyMap.VK_DELETE, false, 1.1f, true, false),
            new KeyDef("PgUp", KeyMap.VK_PRIOR, false, 1.2f, true, false),
            new KeyDef("PgDn", KeyMap.VK_NEXT, false, 1.2f, true, false),
    };

    private final class KeyHolder {
        final TextView view;
        final boolean subtle;
        final boolean accent;
        boolean active;
        boolean pressed;

        KeyHolder(TextView view, boolean subtle, boolean accent) {
            this.view = view;
            this.subtle = subtle;
            this.accent = accent;
        }

        void render(PanelOpacityPreset preset) {
            PanelOpacityPreset safe = preset != null ? preset : PanelOpacityPreset.TRANSLUCENT;
            int bg;
            int stroke;
            int fg;
            float fillAlpha;
            float strokeAlpha;

            if (accent || active) {
                bg = DeckTheme.ACCENT;
                stroke = DeckTheme.ACCENT;
                fg = DeckTheme.ACCENT_FG;
                fillAlpha = Math.max(0.78f, safe.chipBgAlpha);
                strokeAlpha = Math.max(0.88f, safe.strokeAlpha);
            } else {
                bg = pressed ? DeckTheme.SURFACE_2 : (subtle ? DeckTheme.SURFACE_2 : DeckTheme.SURFACE_1);
                stroke = pressed ? DeckTheme.ACCENT : DeckTheme.BORDER;
                fg = DeckTheme.TEXT_PRIMARY;
                fillAlpha = pressed
                        ? Math.max(0.65f, safe.chipBgAlpha)
                        : (subtle ? safe.chipBgAlpha : Math.max(0.16f, safe.chipBgAlpha * 0.85f));
                strokeAlpha = pressed ? Math.max(0.85f, safe.strokeAlpha) : safe.strokeAlpha;
            }

            view.setBackground(DeckTheme.roundedRect(view.getContext(), bg, stroke, fillAlpha, strokeAlpha, 6f, 1f));
            view.setTextColor(fg);
            view.setTypeface(null, (accent || active) ? Typeface.BOLD : Typeface.NORMAL);
            view.setAlpha(pressed ? 0.82f : 1f);
            if (safe == PanelOpacityPreset.TRANSPARENT) {
                view.setShadowLayer(3f, 0f, 1f, 0xCC000000);
            } else {
                view.setShadowLayer(0f, 0f, 0f, 0);
            }
        }
    }

    private final DeckInputDispatcher dispatcher;
    private final DeckSessionBridge bridge;
    private final boolean compact;
    private final EnumMap<ModifierStateMachine.Modifier, TextView> modChips = new EnumMap<>(ModifierStateMachine.Modifier.class);
    private final TextView capsChip;
    private final LinearLayout abcLayer;
    private final LinearLayout symLayer;
    private final KeyHolder shiftKey;
    private final KeyHolder layerToggleKey;
    private final List<KeyHolder> letterHolders = new ArrayList<>();
    private final List<Character> letterChars = new ArrayList<>();
    private final List<KeyHolder> allKeys = new ArrayList<>();

    private boolean symMode = false;
    private boolean capsHint = false;
    private PanelOpacityPreset opacityPreset = PanelOpacityPreset.TRANSLUCENT;

    public VirtualKeyboardPanelView(
            Context context,
            DeckInputDispatcher dispatcher,
            DeckSessionBridge bridge,
            boolean compact
    ) {
        super(context);
        this.dispatcher = dispatcher;
        this.bridge = bridge;
        this.compact = compact;
        setOrientation(VERTICAL);

        int vGap = DeckTheme.dp(context, compact ? 3f : 5f);
        int hGap = DeckTheme.dp(context, compact ? 3f : 4f);

        // Top scrollable modifier / navigation / IME helper strip
        HorizontalScrollView stripScroll = new HorizontalScrollView(context);
        stripScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(context);
        strip.setOrientation(HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        int stripGap = DeckTheme.dp(context, compact ? 4f : 5f);

        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView chip = ChipViews.createChip(context, mod.pcLabel, true, () -> dispatcher.cycleModifier(mod));
            modChips.put(mod, chip);
            strip.addView(chip, ChipViews.wrapParams(stripGap));
        }

        strip.addView(ChipViews.createChip(context, "Esc", true, () -> dispatcher.tapKey(KeyMap.VK_ESCAPE)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "Tab", true, () -> dispatcher.tapKey(KeyMap.VK_TAB)),
                ChipViews.wrapParams(stripGap));
        capsChip = ChipViews.createChip(context, "Caps", true, this::toggleCaps);
        strip.addView(capsChip, ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "←", true, () -> dispatcher.tapKey(KeyMap.VK_LEFT)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "↓", true, () -> dispatcher.tapKey(KeyMap.VK_DOWN)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "↑", true, () -> dispatcher.tapKey(KeyMap.VK_UP)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "→", true, () -> dispatcher.tapKey(KeyMap.VK_RIGHT)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "-", true, () -> dispatcher.tapKey(KeyMap.VK_OEM_MINUS)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "=", true, () -> dispatcher.tapKey(KeyMap.VK_OEM_PLUS)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, ",", true, () -> dispatcher.tapKey(KeyMap.VK_OEM_COMMA)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "Win+Space", true,
                        () -> dispatcher.tapKey(KeyMap.VK_SPACE, ModifierStateMachine.Modifier.WIN)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "Ctrl+Space", true,
                        () -> dispatcher.tapKey(KeyMap.VK_SPACE, ModifierStateMachine.Modifier.CTRL)),
                ChipViews.wrapParams(stripGap));
        strip.addView(ChipViews.createChip(context, "释放", true, () -> {
            dispatcher.releaseAll();
            bridge.showMessage("已释放所有按键与拖拽锁");
        }), ChipViews.wrapParams(0));

        stripScroll.addView(strip, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stripLp.bottomMargin = vGap;
        addView(stripScroll, stripLp);

        // ABC layer (digits + QWERTY 26 letters)
        abcLayer = new LinearLayout(context);
        abcLayer.setOrientation(VERTICAL);

        LinearLayout digitRow = new LinearLayout(context);
        digitRow.setOrientation(HORIZONTAL);
        for (int i = 0; i < DIGIT_ROW.length; i++) {
            KeyDef def = DIGIT_ROW[i];
            KeyHolder kh = createKey(context, def.label, true, false, false, () -> fireDef(def));
            digitRow.addView(kh.view, keyLp(1f, i == DIGIT_ROW.length - 1 ? 0 : hGap));
        }
        abcLayer.addView(digitRow, rowLp(0.85f, vGap, compact ? 26f : 30f));

        LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(HORIZONTAL);
        for (int i = 0; i < LETTER_ROW_1.length; i++) {
            final char letter = LETTER_ROW_1[i];
            KeyHolder kh = createKey(context, String.valueOf(Character.toLowerCase(letter)), false, false, false,
                    () -> fireLetter(letter));
            letterHolders.add(kh);
            letterChars.add(letter);
            row1.addView(kh.view, keyLp(1f, i == LETTER_ROW_1.length - 1 ? 0 : hGap));
        }
        abcLayer.addView(row1, rowLp(1f, vGap, compact ? 30f : 36f));

        LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(HORIZONTAL);
        int sidePad = DeckTheme.dp(context, compact ? 8f : 12f);
        row2.setPadding(sidePad, 0, sidePad, 0);
        for (int i = 0; i < LETTER_ROW_2.length; i++) {
            final char letter = LETTER_ROW_2[i];
            KeyHolder kh = createKey(context, String.valueOf(Character.toLowerCase(letter)), false, false, false,
                    () -> fireLetter(letter));
            letterHolders.add(kh);
            letterChars.add(letter);
            row2.addView(kh.view, keyLp(1f, i == LETTER_ROW_2.length - 1 ? 0 : hGap));
        }
        abcLayer.addView(row2, rowLp(1f, vGap, compact ? 30f : 36f));

        LinearLayout row3 = new LinearLayout(context);
        row3.setOrientation(HORIZONTAL);
        shiftKey = createKey(context, "⇧", true, false, false,
                () -> dispatcher.cycleModifier(ModifierStateMachine.Modifier.SHIFT));
        row3.addView(shiftKey.view, keyLp(1.4f, hGap));
        for (int i = 0; i < LETTER_ROW_3.length; i++) {
            final char letter = LETTER_ROW_3[i];
            KeyHolder kh = createKey(context, String.valueOf(Character.toLowerCase(letter)), false, false, false,
                    () -> fireLetter(letter));
            letterHolders.add(kh);
            letterChars.add(letter);
            row3.addView(kh.view, keyLp(1f, hGap));
        }
        KeyHolder backspaceAbc = createKey(context, "⌫", true, false, true, () -> dispatcher.tapKey(KeyMap.VK_BACK));
        row3.addView(backspaceAbc.view, keyLp(1.4f, 0));
        abcLayer.addView(row3, rowLp(1f, vGap, compact ? 30f : 36f));

        addView(abcLayer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // Symbol layer (?123)
        symLayer = new LinearLayout(context);
        symLayer.setOrientation(VERTICAL);
        symLayer.setVisibility(View.GONE);
        addDefRow(symLayer, context, SYMBOL_ROW_1, hGap, vGap, false);
        addDefRow(symLayer, context, SYMBOL_ROW_2, hGap, vGap, false);
        addDefRow(symLayer, context, SYMBOL_ROW_3, hGap, vGap, false);

        LinearLayout symRow4 = new LinearLayout(context);
        symRow4.setOrientation(HORIZONTAL);
        for (KeyDef def : SYMBOL_ROW_4) {
            KeyHolder kh = createKey(context, def.label, true, false, def.repeat, () -> fireDef(def));
            symRow4.addView(kh.view, keyLp(def.weight, hGap));
        }
        KeyHolder backspaceSym = createKey(context, "⌫", true, false, true, () -> dispatcher.tapKey(KeyMap.VK_BACK));
        symRow4.addView(backspaceSym.view, keyLp(1.3f, 0));
        symLayer.addView(symRow4, rowLp(1f, vGap, compact ? 28f : 34f));

        addView(symLayer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // Persistent bottom row: ?123 / 中/英 / Space / . / ⏎
        LinearLayout bottomRow = new LinearLayout(context);
        bottomRow.setOrientation(HORIZONTAL);
        layerToggleKey = createKey(context, "?123", true, false, false, this::toggleLayer);
        bottomRow.addView(layerToggleKey.view, keyLp(1.35f, hGap));
        KeyHolder imeKey = createKey(context, "中/英", true, false, false, () -> dispatcher.tapKey(KeyMap.VK_LSHIFT));
        bottomRow.addView(imeKey.view, keyLp(1.4f, hGap));
        KeyHolder spaceKey = createKey(context, "Space", false, false, true, () -> dispatcher.tapKey(KeyMap.VK_SPACE));
        bottomRow.addView(spaceKey.view, keyLp(3.2f, hGap));
        KeyHolder dotKey = createKey(context, ".", false, false, false, () -> dispatcher.tapKey(KeyMap.VK_OEM_PERIOD));
        bottomRow.addView(dotKey.view, keyLp(0.95f, hGap));
        KeyHolder enterKey = createKey(context, "⏎", false, true, false, () -> dispatcher.tapKey(KeyMap.VK_RETURN));
        bottomRow.addView(enterKey.view, keyLp(1.45f, 0));
        addView(bottomRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, DeckTheme.dp(context, compact ? 34f : 40f)));

        syncState();
        applyOpacity(opacityPreset);
    }

    public void applyOpacity(PanelOpacityPreset preset) {
        if (preset == null) {
            return;
        }
        this.opacityPreset = preset;
        for (KeyHolder kh : allKeys) {
            kh.render(preset);
        }
        ChipViews.applyOpacityTree(this, preset);
    }

    public void syncState() {
        for (ModifierStateMachine.Modifier mod : ModifierStateMachine.ORDER) {
            TextView chip = modChips.get(mod);
            if (chip != null) {
                ChipViews.styleModifierChip(chip, mod.pcLabel, dispatcher.getModifiers().getMode(mod), true);
            }
        }
        ChipViews.styleChip(capsChip, capsHint, ChipViews.Tone.ACCENT, 6f);

        ModifierStateMachine.Mode shiftMode = dispatcher.getModifiers().getMode(ModifierStateMachine.Modifier.SHIFT);
        boolean upper = shiftMode != ModifierStateMachine.Mode.OFF || capsHint;
        for (int i = 0; i < letterHolders.size(); i++) {
            char ch = letterChars.get(i);
            letterHolders.get(i).view.setText(String.valueOf(upper ? ch : Character.toLowerCase(ch)));
        }

        shiftKey.view.setText(shiftMode == ModifierStateMachine.Mode.LOCKED ? "⇪" : "⇧");
        shiftKey.active = shiftMode != ModifierStateMachine.Mode.OFF;
        shiftKey.render(opacityPreset);

        layerToggleKey.view.setText(symMode ? "ABC" : "?123");
        abcLayer.setVisibility(symMode ? View.GONE : View.VISIBLE);
        symLayer.setVisibility(symMode ? View.VISIBLE : View.GONE);
    }

    private void toggleLayer() {
        symMode = !symMode;
        syncState();
    }

    private void toggleCaps() {
        capsHint = !capsHint;
        dispatcher.tapKey(KeyMap.VK_CAPITAL);
        syncState();
    }

    private void fireLetter(char letter) {
        int vk = KeyMap.letterToVk(letter);
        if (vk != 0) {
            dispatcher.tapKey(vk);
        }
    }

    private void fireDef(KeyDef def) {
        if (def.shift) {
            dispatcher.tapKey(def.vkCode, ModifierStateMachine.Modifier.SHIFT);
        } else {
            dispatcher.tapKey(def.vkCode);
        }
    }

    private void addDefRow(LinearLayout parent, Context context, KeyDef[] defs, int hGap, int vGap, boolean subtle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        for (int i = 0; i < defs.length; i++) {
            KeyDef def = defs[i];
            KeyHolder kh = createKey(context, def.label, subtle || def.subtle, false, def.repeat, () -> fireDef(def));
            row.addView(kh.view, keyLp(def.weight, i == defs.length - 1 ? 0 : hGap));
        }
        parent.addView(row, rowLp(1f, vGap, compact ? 28f : 34f));
    }

    private KeyHolder createKey(
            Context context,
            String label,
            boolean subtle,
            boolean accent,
            boolean repeat,
            Runnable onFire
    ) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(label.length() > 2 ? 10.5f : (compact ? 12.5f : 14f));
        int hPad = DeckTheme.dp(context, 1f);
        tv.setPadding(hPad, 0, hPad, 0);

        final KeyHolder holder = new KeyHolder(tv, subtle, accent);
        allKeys.add(holder);
        holder.render(opacityPreset);

        final Handler handler = repeat ? new Handler(Looper.getMainLooper()) : null;
        final Runnable repeatTask = repeat ? new Runnable() {
            @Override
            public void run() {
                onFire.run();
                handler.postDelayed(this, REPEAT_INTERVAL_MS);
            }
        } : null;

        tv.setOnTouchListener((View v, MotionEvent event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    holder.pressed = true;
                    holder.render(opacityPreset);
                    if (handler != null) {
                        handler.removeCallbacks(repeatTask);
                    }
                    onFire.run();
                    if (handler != null) {
                        handler.postDelayed(repeatTask, REPEAT_INITIAL_DELAY_MS);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (handler != null) {
                        handler.removeCallbacks(repeatTask);
                    }
                    holder.pressed = false;
                    holder.render(opacityPreset);
                    return true;
                default:
                    return false;
            }
        });

        if (handler != null) {
            tv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    handler.removeCallbacks(repeatTask);
                    holder.pressed = false;
                    holder.render(opacityPreset);
                }
            });
        }

        return holder;
    }

    private LinearLayout.LayoutParams rowLp(float weight, int bottomMarginPx, float minHeightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, weight);
        lp.bottomMargin = bottomMarginPx;
        return lp;
    }

    private static LinearLayout.LayoutParams keyLp(float weight, int marginEndPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight);
        lp.setMarginEnd(marginEndPx);
        return lp;
    }
}
