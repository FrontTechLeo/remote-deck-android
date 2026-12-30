package com.limelight.deck.bridge;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.deck.core.FloatingBoundsMath;
import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.PanelOpacityPreset;
import com.limelight.deck.core.SensitivityPreset;
import com.limelight.deck.core.TouchpadMath;

/**
 * Lightweight SharedPreferences store for Remote Deck UX preferences, including per-form-factor
 * preferred resolution/FPS memory for Apollo virtual display sessions.
 */
public final class DeckPreferences {
    public static final String SLOT_RESTORE_PILL = "restore_pill";
    public static final String SLOT_LANDSCAPE_CAPSULE = "landscape_capsule";
    public static final String SLOT_LANDSCAPE_DRAWER = "landscape_drawer";
    public static final String SLOT_TABLET_PILL = "tablet_pill";
    public static final String SLOT_TABLET_BAR = "tablet_bar";
    public static final String SLOT_TABLET_DRAWER = "tablet_drawer";

    private static final String PREF_NAME = "remote_deck_prefs";

    private static final String KEY_DECK_ENABLED = "deck_enabled";
    private static final String KEY_SPLIT_RATIO = "split_ratio";
    private static final String KEY_SENSITIVITY = "sensitivity";
    private static final String KEY_NATURAL_SCROLL = "natural_scroll";
    private static final String KEY_SHOW_H_SCROLL = "show_h_scroll";
    private static final String KEY_USER_MOUSE_MODE = "user_mouse_mode";
    private static final String KEY_RES_PREFIX = "pref_res_";
    private static final String KEY_FPS_PREFIX = "pref_fps_";
    private static final String KEY_PANEL_OPACITY = "panel_opacity";
    private static final String KEY_POS_X_PREFIX = "float_pos_x_";
    private static final String KEY_POS_Y_PREFIX = "float_pos_y_";
    private static final String[] ALL_FLOAT_SLOTS = new String[] {
            SLOT_RESTORE_PILL,
            SLOT_LANDSCAPE_CAPSULE,
            SLOT_LANDSCAPE_DRAWER,
            SLOT_TABLET_PILL,
            SLOT_TABLET_BAR,
            SLOT_TABLET_DRAWER
    };

    private final SharedPreferences prefs;

    public DeckPreferences(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isDeckEnabled() {
        return prefs.getBoolean(KEY_DECK_ENABLED, true);
    }

    public void setDeckEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DECK_ENABLED, enabled).apply();
    }

    public double getSplitRatio() {
        return TouchpadMath.clampSplitRatio(prefs.getFloat(KEY_SPLIT_RATIO, (float) TouchpadMath.DEFAULT_SPLIT_RATIO));
    }

    public void setSplitRatio(double ratio) {
        prefs.edit().putFloat(KEY_SPLIT_RATIO, (float) TouchpadMath.clampSplitRatio(ratio)).apply();
    }

    public SensitivityPreset getSensitivity() {
        return SensitivityPreset.fromName(prefs.getString(KEY_SENSITIVITY, SensitivityPreset.MEDIUM.name()));
    }

    public void setSensitivity(SensitivityPreset preset) {
        if (preset != null) {
            prefs.edit().putString(KEY_SENSITIVITY, preset.name()).apply();
        }
    }

    public boolean isNaturalScroll() {
        return prefs.getBoolean(KEY_NATURAL_SCROLL, true);
    }

    public void setNaturalScroll(boolean natural) {
        prefs.edit().putBoolean(KEY_NATURAL_SCROLL, natural).apply();
    }

    public boolean isShowHorizontalScroll() {
        return prefs.getBoolean(KEY_SHOW_H_SCROLL, false);
    }

    public void setShowHorizontalScroll(boolean show) {
        prefs.edit().putBoolean(KEY_SHOW_H_SCROLL, show).apply();
    }

    public FormFactorClassifier.MouseMode getPreferredMouseMode(FormFactorClassifier.FormFactor formFactor) {
        String key = KEY_USER_MOUSE_MODE + "_" + FormFactorClassifier.resolutionProfileKey(formFactor);
        String defaultMode = formFactor == FormFactorClassifier.FormFactor.TABLET_ADAPTIVE
                ? FormFactorClassifier.MouseMode.DIRECT_TOUCH.name()
                : FormFactorClassifier.MouseMode.TRACKPAD.name();
        String raw = prefs.getString(key, defaultMode);
        try {
            return FormFactorClassifier.MouseMode.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return FormFactorClassifier.MouseMode.TRACKPAD;
        }
    }

    public void setPreferredMouseMode(FormFactorClassifier.FormFactor formFactor, FormFactorClassifier.MouseMode mode) {
        if (mode == null || mode == FormFactorClassifier.MouseMode.HARDWARE_PASSTHROUGH) {
            return;
        }
        String key = KEY_USER_MOUSE_MODE + "_" + FormFactorClassifier.resolutionProfileKey(formFactor);
        prefs.edit().putString(key, mode.name()).apply();
    }

    public void saveResolutionProfile(FormFactorClassifier.FormFactor formFactor, int width, int height, int fps) {
        String bucket = FormFactorClassifier.resolutionProfileKey(formFactor);
        if (width > 0 && height > 0) {
            prefs.edit()
                    .putString(KEY_RES_PREFIX + bucket, width + "x" + height)
                    .putInt(KEY_FPS_PREFIX + bucket, Math.max(30, fps))
                    .apply();
        }
    }

    public String getResolutionProfileSummary(FormFactorClassifier.FormFactor formFactor) {
        String bucket = FormFactorClassifier.resolutionProfileKey(formFactor);
        String res = prefs.getString(KEY_RES_PREFIX + bucket, "");
        int fps = prefs.getInt(KEY_FPS_PREFIX + bucket, 0);
        if (res.isEmpty()) {
            return "";
        }
        return fps > 0 ? res + "@" + fps : res;
    }

    public PanelOpacityPreset getPanelOpacity() {
        return PanelOpacityPreset.fromName(prefs.getString(KEY_PANEL_OPACITY, PanelOpacityPreset.TRANSLUCENT.name()));
    }

    public void setPanelOpacity(PanelOpacityPreset preset) {
        if (preset != null) {
            prefs.edit().putString(KEY_PANEL_OPACITY, preset.name()).apply();
        }
    }

    public float[] getFloatingPosition(String slotKey) {
        if (slotKey == null || slotKey.isEmpty()) {
            return null;
        }
        String kx = KEY_POS_X_PREFIX + slotKey;
        String ky = KEY_POS_Y_PREFIX + slotKey;
        if (!prefs.contains(kx) || !prefs.contains(ky)) {
            return null;
        }
        return new float[] {
                FloatingBoundsMath.clamp(prefs.getFloat(kx, 0f), 0f, 1f),
                FloatingBoundsMath.clamp(prefs.getFloat(ky, 0f), 0f, 1f)
        };
    }

    public void setFloatingPosition(String slotKey, float fracX, float fracY) {
        if (slotKey == null || slotKey.isEmpty()) {
            return;
        }
        prefs.edit()
                .putFloat(KEY_POS_X_PREFIX + slotKey, FloatingBoundsMath.clamp(fracX, 0f, 1f))
                .putFloat(KEY_POS_Y_PREFIX + slotKey, FloatingBoundsMath.clamp(fracY, 0f, 1f))
                .apply();
    }

    public void resetFloatingPositions() {
        SharedPreferences.Editor editor = prefs.edit();
        for (String slot : ALL_FLOAT_SLOTS) {
            editor.remove(KEY_POS_X_PREFIX + slot);
            editor.remove(KEY_POS_Y_PREFIX + slot);
        }
        editor.apply();
    }
}
