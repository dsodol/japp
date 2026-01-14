package com.sodol.japp.core;

import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Display;

public class Global_UI_Utils {

    private static Display DISPLAY;

    public static Font createFont(String name, int size, int style) {
        FontData fd = new FontData(name, size, style);
        fd.data.lfQuality = 5;  // CLEARTYPE_QUALITY
        return new Font(DISPLAY, fd);
    }

    public static Font createFont(FontData fontData) {
        FontData fd = new FontData(fontData);
        fd.data.lfQuality = 5;  // CLEARTYPE_QUALITY
        return new Font(DISPLAY, fd);
    }

    public static Display getDISPLAY() {
        return DISPLAY;
    }

    public static void setDISPLAY(Display DISPLAY) {
        Global_UI_Utils.DISPLAY = DISPLAY;
    }
}
