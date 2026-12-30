package com.limelight.deck.core;

/**
 * Classifies current window size, orientation, and connected hardware peripherals
 * into the three adaptive Remote Deck layouts defined in the design spec.
 * Pure Java — zero Android SDK dependency.
 */
public final class FormFactorClassifier {

    public enum FormFactor {
        PHONE_PORTRAIT,
        PHONE_LANDSCAPE,
        TABLET_ADAPTIVE
    }

    public enum MouseMode {
        TRACKPAD,
        DIRECT_TOUCH,
        HARDWARE_PASSTHROUGH
    }

    public static final int TABLET_MIN_WIDTH_DP = 600;
    public static final int TABLET_MIN_HEIGHT_DP = 520;

    private FormFactorClassifier() {
    }

    public static FormFactor classify(int widthDp, int heightDp, boolean isLandscape) {
        int smallest = Math.min(widthDp, heightDp);
        if (smallest >= TABLET_MIN_WIDTH_DP) {
            return FormFactor.TABLET_ADAPTIVE;
        }
        if (isLandscape && widthDp >= 840 && heightDp >= TABLET_MIN_HEIGHT_DP) {
            return FormFactor.TABLET_ADAPTIVE;
        }
        return isLandscape ? FormFactor.PHONE_LANDSCAPE : FormFactor.PHONE_PORTRAIT;
    }

    /**
     * Resolves the effective mouse mode when external hardware devices attach or detach.
     */
    public static MouseMode resolveMouseMode(
            FormFactor formFactor,
            MouseMode userPreferredMode,
            boolean hasHardwareMouse,
            boolean hasHardwareKeyboard
    ) {
        if (hasHardwareMouse) {
            return MouseMode.HARDWARE_PASSTHROUGH;
        }
        if (userPreferredMode != null && userPreferredMode != MouseMode.HARDWARE_PASSTHROUGH) {
            return userPreferredMode;
        }
        if (formFactor == FormFactor.TABLET_ADAPTIVE && !hasHardwareKeyboard) {
            return MouseMode.DIRECT_TOUCH;
        }
        return MouseMode.TRACKPAD;
    }

    /**
     * Returns true when the tablet workspace should auto-collapse virtual controls
     * into a clean fullscreen desktop view.
     */
    public static boolean shouldAutoHideVirtualControls(
            FormFactor formFactor,
            boolean hasHardwareKeyboard,
            boolean hasHardwareMouse
    ) {
        return formFactor == FormFactor.TABLET_ADAPTIVE && (hasHardwareKeyboard || hasHardwareMouse);
    }

    /**
     * Storage bucket key for remembering preferred Apollo virtual-display resolution/FPS per form factor.
     */
    public static String resolutionProfileKey(FormFactor formFactor) {
        return formFactor == FormFactor.TABLET_ADAPTIVE ? "tablet" : "phone_portrait";
    }
}
