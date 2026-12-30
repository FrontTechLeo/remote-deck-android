package com.limelight.deck.input;

import android.view.MotionEvent;
import android.view.View;

import com.limelight.deck.bridge.DeckSessionBridge;

/**
 * Lightweight stylus handler mapping TOOL_TYPE_STYLUS / TOOL_TYPE_ERASER events
 * to absolute pointer positioning, left click/drag, and stylus side-button right click.
 */
public final class StylusHandler {
    private final DeckInputDispatcher dispatcher;
    private boolean secondaryDown = false;

    public StylusHandler(DeckInputDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    public boolean isStylusEvent(MotionEvent event) {
        if (event == null || event.getPointerCount() == 0) {
            return false;
        }
        int toolType = event.getToolType(0);
        return toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER;
    }

    /**
     * Handles a stylus motion event relative to the given viewport view.
     * @return true if consumed as stylus input.
     */
    public boolean handle(View viewport, MotionEvent event) {
        if (!isStylusEvent(event) || viewport == null) {
            return false;
        }

        float w = Math.max(1f, viewport.getWidth());
        float h = Math.max(1f, viewport.getHeight());
        float nx = Math.max(0f, Math.min(1f, event.getX(0) / w));
        float ny = Math.max(0f, Math.min(1f, event.getY(0) / h));
        boolean sideButton = (event.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
                dispatcher.moveAbsolute(nx, ny);
                return true;

            case MotionEvent.ACTION_DOWN:
                dispatcher.moveAbsolute(nx, ny);
                if (sideButton) {
                    secondaryDown = true;
                    dispatcher.setMouseButton(DeckSessionBridge.MouseButton.RIGHT, true);
                } else {
                    secondaryDown = false;
                    dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, true);
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                dispatcher.moveAbsolute(nx, ny);
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (secondaryDown) {
                    secondaryDown = false;
                    dispatcher.setMouseButton(DeckSessionBridge.MouseButton.RIGHT, false);
                } else if (!dispatcher.isDragLocked()) {
                    dispatcher.setMouseButton(DeckSessionBridge.MouseButton.LEFT, false);
                }
                return true;

            default:
                return false;
        }
    }
}
