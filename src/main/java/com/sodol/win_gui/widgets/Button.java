package com.sodol.win_gui.widgets;

import com.sodol.win_gui.core.WinControl;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Push button.
 */
public class Button extends WinControl {

    public Button(String text, int x, int y, int width, int height) {
        super(text, x, y, width, height);
    }

    @Override
    protected String windowClass() {
        return "BUTTON";
    }

    @Override
    protected int windowStyle() {
        return Windows_h.WS_CHILD() | Windows_h.WS_VISIBLE() | Windows_h.BS_PUSHBUTTON();
    }

    @Override
    public void handleCommand(int notificationCode) {
        if (notificationCode == Windows_h.BN_CLICKED()) {
            onClick();
        }
    }

    /**
     * Called when button is clicked. Override in subclass or anonymous class.
     */
    protected void onClick() {
        log.debug("Button clicked: {}", text);
    }
}
