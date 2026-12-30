package com.limelight.deck.input;

import android.content.Context;
import android.hardware.input.InputManager;
import android.view.InputDevice;

/**
 * Monitors external Bluetooth/USB physical keyboards and mice via InputManager.
 * Enables seamless auto-switching to clean fullscreen direct control on tablets.
 */
public final class HardwareInputDetector implements InputManager.InputDeviceListener {

    public interface Listener {
        void onPeripheralsChanged(boolean hasKeyboard, boolean hasMouse);
    }

    private final InputManager inputManager;
    private final Listener listener;
    private boolean registered = false;
    private boolean hasKeyboard = false;
    private boolean hasMouse = false;

    public HardwareInputDetector(Context context, Listener listener) {
        this.inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        this.listener = listener;
        refreshState(false);
    }

    public void start() {
        if (!registered && inputManager != null) {
            inputManager.registerInputDeviceListener(this, null);
            registered = true;
        }
        refreshState(true);
    }

    public void stop() {
        if (registered && inputManager != null) {
            inputManager.unregisterInputDeviceListener(this);
            registered = false;
        }
    }

    public boolean hasHardwareKeyboard() {
        return hasKeyboard;
    }

    public boolean hasHardwareMouse() {
        return hasMouse;
    }

    private void refreshState(boolean notify) {
        boolean kb = false;
        boolean mouse = false;
        if (inputManager != null) {
            for (int id : inputManager.getInputDeviceIds()) {
                InputDevice device = inputManager.getInputDevice(id);
                if (device == null || device.isVirtual()) {
                    continue;
                }
                int sources = device.getSources();
                if (!kb && (sources & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
                        && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
                    kb = true;
                }
                if (!mouse && ((sources & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                        || (sources & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE
                        || (sources & InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD)) {
                    mouse = true;
                }
            }
        }
        boolean changed = (kb != hasKeyboard) || (mouse != hasMouse);
        hasKeyboard = kb;
        hasMouse = mouse;
        if (notify && changed && listener != null) {
            listener.onPeripheralsChanged(hasKeyboard, hasMouse);
        }
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        refreshState(true);
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        refreshState(true);
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        refreshState(true);
    }
}
