package com.sodol.japp.dsml.cascading_text_style;

import com.sodol.japp.ui.FontStyle;

public class EmptyCascadingFontStyle extends CascadingFontStyle {

    @Override
    public CascadingFontStyle setFontType(CTS_FontTypeEnum value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setFontName(String value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setSize(Integer value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setBold(Boolean value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setItalic(Boolean value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setStrike(Boolean value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public CascadingFontStyle setUnderline(Boolean value) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    void set(CTS_Field field) {
        throw new UnsupportedOperationException("Empty cascading font style is immutable");
    }

    @Override
    public FontStyle buildFromParent(FontStyle parent) {
        return parent;
    }
}
