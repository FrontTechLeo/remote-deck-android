package com.limelight.deck;

import com.limelight.deck.core.FormFactorClassifier;
import com.limelight.deck.core.FormFactorClassifier.FormFactor;
import com.limelight.deck.core.FormFactorClassifier.MouseMode;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FormFactorClassifierTest {

    @Test
    public void classifiesPhoneAndTabletLayouts() {
        assertEquals(FormFactor.PHONE_PORTRAIT, FormFactorClassifier.classify(412, 915, false));
        assertEquals(FormFactor.PHONE_LANDSCAPE, FormFactorClassifier.classify(915, 412, true));
        assertEquals(FormFactor.TABLET_ADAPTIVE, FormFactorClassifier.classify(1200, 750, true));
        assertEquals(FormFactor.TABLET_ADAPTIVE, FormFactorClassifier.classify(750, 1200, false));
        assertEquals(FormFactor.TABLET_ADAPTIVE, FormFactorClassifier.classify(880, 560, true));
    }

    @Test
    public void resolvesPeripheralAutoSwitch() {
        assertEquals(MouseMode.HARDWARE_PASSTHROUGH,
                FormFactorClassifier.resolveMouseMode(FormFactor.TABLET_ADAPTIVE, MouseMode.DIRECT_TOUCH, true, true));
        assertEquals(MouseMode.DIRECT_TOUCH,
                FormFactorClassifier.resolveMouseMode(FormFactor.TABLET_ADAPTIVE, null, false, false));
        assertEquals(MouseMode.TRACKPAD,
                FormFactorClassifier.resolveMouseMode(FormFactor.PHONE_PORTRAIT, null, false, false));
    }

    @Test
    public void autoHidesVirtualControlsOnlyOnTabletWithPeripherals() {
        assertTrue(FormFactorClassifier.shouldAutoHideVirtualControls(FormFactor.TABLET_ADAPTIVE, true, false));
        assertTrue(FormFactorClassifier.shouldAutoHideVirtualControls(FormFactor.TABLET_ADAPTIVE, false, true));
        assertFalse(FormFactorClassifier.shouldAutoHideVirtualControls(FormFactor.TABLET_ADAPTIVE, false, false));
        assertFalse(FormFactorClassifier.shouldAutoHideVirtualControls(FormFactor.PHONE_PORTRAIT, true, true));
    }
}
