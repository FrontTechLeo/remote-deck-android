package com.limelight.deck.core;

/**
 * Three-tier panel opacity presets biased toward see-through glass so users can read
 * the underlying PC view while positioning the mouse over overlapping areas or typing.
 */
public enum PanelOpacityPreset {
    OPAQUE("不透明", "实底", 1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f),
    TRANSLUCENT("半透明", "半透", 0.56f, 0.28f, 0.34f, 0.60f, 0.78f, 0.95f),
    TRANSPARENT("高透明", "高透", 0.22f, 0.10f, 0.14f, 0.34f, 0.58f, 0.88f);

    public final String label;
    public final String shortLabel;
    public final float panelBgAlpha;
    public final float padBgAlpha;
    public final float inputBgAlpha;
    public final float chipBgAlpha;
    public final float strokeAlpha;
    public final float contentAlpha;

    PanelOpacityPreset(
            String label,
            String shortLabel,
            float panelBgAlpha,
            float padBgAlpha,
            float inputBgAlpha,
            float chipBgAlpha,
            float strokeAlpha,
            float contentAlpha
    ) {
        this.label = label;
        this.shortLabel = shortLabel;
        this.panelBgAlpha = panelBgAlpha;
        this.padBgAlpha = padBgAlpha;
        this.inputBgAlpha = inputBgAlpha;
        this.chipBgAlpha = chipBgAlpha;
        this.strokeAlpha = strokeAlpha;
        this.contentAlpha = contentAlpha;
    }

    public PanelOpacityPreset next() {
        PanelOpacityPreset[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static PanelOpacityPreset fromName(String raw) {
        if (raw == null) {
            return TRANSLUCENT;
        }
        for (PanelOpacityPreset p : values()) {
            if (p.name().equalsIgnoreCase(raw)) {
                return p;
            }
        }
        return TRANSLUCENT;
    }
}
