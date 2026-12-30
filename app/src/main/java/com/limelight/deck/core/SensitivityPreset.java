package com.limelight.deck.core;

/**
 * Sensitivity presets for the relative trackpad, ported directly from paseo-remote-deck.
 * At MEDIUM (default), dragging across ~90% of the trackpad width spans roughly 100%
 * of the host desktop width.
 */
public enum SensitivityPreset {
    SLOW(0.6, "慢"),
    MEDIUM(1.0, "中"),
    FAST(1.45, "快"),
    TURBO(2.0, "极速");

    public final double factor;
    public final String label;

    SensitivityPreset(double factor, String label) {
        this.factor = factor;
        this.label = label;
    }

    public static SensitivityPreset fromName(String name) {
        if (name == null) {
            return MEDIUM;
        }
        for (SensitivityPreset preset : values()) {
            if (preset.name().equalsIgnoreCase(name)) {
                return preset;
            }
        }
        return MEDIUM;
    }
}
