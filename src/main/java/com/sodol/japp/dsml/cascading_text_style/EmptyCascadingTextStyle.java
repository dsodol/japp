package com.sodol.japp.dsml.cascading_text_style;

public class EmptyCascadingTextStyle extends CascadingTextStyle {

    @Override
    public CascadingFontStyle getFontStyle() {
        return CascadingFontStyle.EMPTY;
    }

    @Override
    public CascadingTextStyle setColor(Integer value) {
        throw new UnsupportedOperationException("Empty cascading text style is immutable");
    }

    @Override
    public CascadingTextStyle setBgStyle(CTS_BgStyleEnum value) {
        throw new UnsupportedOperationException("Empty cascading text style is immutable");
    }

    @Override
    public CascadingTextStyle setSubSuperScript(CTS_SubSuperScriptEnum value) {
        throw new UnsupportedOperationException("Empty cascading text style is immutable");
    }

    @Override
    void set(CTS_Field field) {
        throw new UnsupportedOperationException("Empty cascading text style is immutable");
    }

    @Override
    public TextStyle buildFromParent(TextStyle parent) {
        return parent;
    }
}
