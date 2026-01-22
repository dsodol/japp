package com.sodol.win_gui.widgets;

import com.sodol.win_gui.core.WinControl;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Static text label.
 */
public class Label extends WinControl {

    public Label(String text, int x, int y, int width, int height) {
        super(text, x, y, width, height);
    }

    @Override
    protected String windowClass() {
        return "STATIC";
    }

    @Override
    protected int windowStyle() {
        return Windows_h.WS_CHILD() | Windows_h.WS_VISIBLE() | Windows_h.SS_LEFT();
    }
}
