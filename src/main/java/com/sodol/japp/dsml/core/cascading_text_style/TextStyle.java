package com.sodol.japp.dsml.core.cascading_text_style;

import com.sodol.japp.ui.FontStyle;

public record TextStyle(FontStyle fontStyle, int color) {
    public TextStyle() {
        this(new FontStyle(), 0);
    }

    public TextStyle(FontStyle fontStyle, int color) {
        this.fontStyle = fontStyle;
        this.color = color;
    }
};
