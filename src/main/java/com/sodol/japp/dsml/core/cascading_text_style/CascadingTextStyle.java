package com.sodol.japp.dsml.core.cascading_text_style;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

public class CascadingTextStyle {

    public static final CascadingTextStyle EMPTY = new EmptyCascadingTextStyle();

    protected final CascadingFontStyle fontStyle = new CascadingFontStyle();

    protected final Map<CTS_Field_Enum, Object> fields = new HashMap<>();

    public static final EnumSet<CTS_Field_Enum> allTextStyleFields = EnumSet.of(
            CTS_Field_Enum.COLOR,
            CTS_Field_Enum.BG_STYLE,
            CTS_Field_Enum.SUB_SUPER_SCRIPT
    );

    public CascadingTextStyle() {
    }

    public CascadingTextStyle(CascadingTextStyle src) {
        fontStyle.copyFrom(src.fontStyle);
        for (CTS_Field_Enum field : src.fields.keySet()) {
            Object value = src.fields.get(field);
            fields.put(field, value);
        }
    }

    public void absorb(CascadingTextStyle src) {
        fontStyle.absorb(src.fontStyle);
        for (CTS_Field_Enum field : src.fields.keySet()) {
            Object value = src.fields.get(field);
            fields.put(field, value);
        }
    }

    // --- Getters ---

    public CascadingFontStyle getFontStyle() {
        return fontStyle;
    }

    public Integer getColor() {
        return (Integer) fields.get(CTS_Field_Enum.COLOR);
    }

    public CTS_BgStyleEnum getBgStyle() {
        return (CTS_BgStyleEnum) fields.get(CTS_Field_Enum.BG_STYLE);
    }

    public CTS_SubSuperScriptEnum getSubSuperScript() {
        return (CTS_SubSuperScriptEnum) fields.get(CTS_Field_Enum.SUB_SUPER_SCRIPT);
    }

    // --- Setters ---

    public CascadingTextStyle setColor(Integer value) {
        if (value == null) fields.remove(CTS_Field_Enum.COLOR);
        else fields.put(CTS_Field_Enum.COLOR, value);
        return this;
    }

    public CascadingTextStyle setBgStyle(CTS_BgStyleEnum value) {
        if (value == null) fields.remove(CTS_Field_Enum.BG_STYLE);
        else fields.put(CTS_Field_Enum.BG_STYLE, value);
        return this;
    }

    public CascadingTextStyle setSubSuperScript(CTS_SubSuperScriptEnum value) {
        if (value == null) fields.remove(CTS_Field_Enum.SUB_SUPER_SCRIPT);
        else fields.put(CTS_Field_Enum.SUB_SUPER_SCRIPT, value);
        return this;
    }

    // --- Utility ---

    public boolean isEmpty() {
        return fields.isEmpty() && fontStyle.isEmpty();
    }

    public boolean isComplete() {
        return fields.size() == allTextStyleFields.size() & fontStyle.isComplete();
    }

    void set(CTS_Field field) {
        if (field.isFontStyleField()) {
            fontStyle.set(field);
        } else {
            fields.put(field.fieldType(), field.value());
        }

    }

    public TextStyle buildTextStyle() {
        return new TextStyle(
                fontStyle.buildFontStyle(),
                getColor() != null ? getColor() : 0
        );
    }

    public TextStyle buildFromParent(TextStyle parent) {
        if (isEmpty()) {
            return parent;
        }
        return new TextStyle(
                fontStyle.buildFromParent(parent.fontStyle()),
                getColor() != null ? getColor() : parent.color()
        );
    }
}
