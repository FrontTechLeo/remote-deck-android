package com.limelight.deck;

import com.limelight.deck.core.PanelOpacityPreset;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PanelOpacityPresetTest {
    @Test
    public void cyclesThroughAllThreeStatesAndWraps() {
        assertEquals(PanelOpacityPreset.TRANSLUCENT, PanelOpacityPreset.OPAQUE.next());
        assertEquals(PanelOpacityPreset.TRANSPARENT, PanelOpacityPreset.TRANSLUCENT.next());
        assertEquals(PanelOpacityPreset.OPAQUE, PanelOpacityPreset.TRANSPARENT.next());
    }

    @Test
    public void fromNameFallsBackToTranslucent() {
        assertEquals(PanelOpacityPreset.TRANSLUCENT, PanelOpacityPreset.fromName(null));
        assertEquals(PanelOpacityPreset.TRANSLUCENT, PanelOpacityPreset.fromName("unknown"));
        assertEquals(PanelOpacityPreset.TRANSPARENT, PanelOpacityPreset.fromName("transparent"));
    }

    @Test
    public void opacityValuesDecreaseMonotonicallyAndBiasTransparent() {
        PanelOpacityPreset op = PanelOpacityPreset.OPAQUE;
        PanelOpacityPreset mid = PanelOpacityPreset.TRANSLUCENT;
        PanelOpacityPreset hi = PanelOpacityPreset.TRANSPARENT;
        assertTrue(op.panelBgAlpha > mid.panelBgAlpha && mid.panelBgAlpha > hi.panelBgAlpha);
        assertTrue(op.padBgAlpha > mid.padBgAlpha && mid.padBgAlpha > hi.padBgAlpha);
        assertTrue(op.inputBgAlpha > mid.inputBgAlpha && mid.inputBgAlpha > hi.inputBgAlpha);
        assertTrue(hi.padBgAlpha <= 0.15f);
        assertTrue(hi.strokeAlpha > hi.panelBgAlpha);
        assertTrue(hi.contentAlpha >= 0.80f);
    }
}
