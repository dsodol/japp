package com.sodol.japp.dsml.core.cascading_text_style;

import com.sodol.japp.ui.FontStyle;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

public class CascadingFontStyle {

    public static final CascadingFontStyle EMPTY = new EmptyCascadingFontStyle();

    protected final Map<CTS_Field_Enum, Object> fields = new HashMap<>();

    public final static EnumSet<CTS_Field_Enum> allFontStyleFields = EnumSet.of(
            CTS_Field_Enum.FONT_TYPE,
            CTS_Field_Enum.FONT_NAME,
            CTS_Field_Enum.SIZE,
            CTS_Field_Enum.STRIKE,
            CTS_Field_Enum.UNDERLINE,
            CTS_Field_Enum.BOLD,
            CTS_Field_Enum.ITALIC
    );

    public CascadingFontStyle() {
    }

    public CascadingFontStyle(CascadingFontStyle src) {
        for (CTS_Field_Enum field : src.fields.keySet()) {
            Object value = src.fields.get(field);
            fields.put(field, value);
        }
    }

    public void copyFrom(CascadingFontStyle src) {
        fields.clear();
        for (CTS_Field_Enum field : src.fields.keySet()) {
            Object value = src.fields.get(field);
            fields.put(field, value);
        }
    }

    public void absorb(CascadingFontStyle src) {
        for (CTS_Field_Enum field : src.fields.keySet()) {
            Object value = src.fields.get(field);
            fields.put(field, value);
        }
    }


    // --- Getters ---

    public CTS_FontTypeEnum getFontType() {
        return (CTS_FontTypeEnum) fields.get(CTS_Field_Enum.FONT_TYPE);
    }

    public String getFontName() {
        return (String) fields.get(CTS_Field_Enum.FONT_NAME);
    }

    public Integer getSize() {
        return (Integer) fields.get(CTS_Field_Enum.SIZE);
    }

    public Boolean getBold() {
        return (Boolean) fields.get(CTS_Field_Enum.BOLD);
    }

    public Boolean getItalic() {
        return (Boolean) fields.get(CTS_Field_Enum.ITALIC);
    }

    public Boolean getStrike() {
        return (Boolean) fields.get(CTS_Field_Enum.STRIKE);
    }

    public Boolean getUnderline() {
        return (Boolean) fields.get(CTS_Field_Enum.UNDERLINE);
    }

    // --- Setters ---

    public CascadingFontStyle setFontType(CTS_FontTypeEnum value) {
        if (value == null) fields.remove(CTS_Field_Enum.FONT_TYPE);
        else fields.put(CTS_Field_Enum.FONT_TYPE, value);
        return this;
    }

    public CascadingFontStyle setFontName(String value) {
        if (value == null) fields.remove(CTS_Field_Enum.FONT_NAME);
        else fields.put(CTS_Field_Enum.FONT_NAME, value);
        return this;
    }

    public CascadingFontStyle setSize(Integer value) {
        if (value == null) fields.remove(CTS_Field_Enum.SIZE);
        else fields.put(CTS_Field_Enum.SIZE, value);
        return this;
    }

    public CascadingFontStyle setBold(Boolean value) {
        if (value == null) fields.remove(CTS_Field_Enum.BOLD);
        else fields.put(CTS_Field_Enum.BOLD, value);
        return this;
    }

    public CascadingFontStyle setItalic(Boolean value) {
        if (value == null) fields.remove(CTS_Field_Enum.ITALIC);
        else fields.put(CTS_Field_Enum.ITALIC, value);
        return this;
    }

    public CascadingFontStyle setStrike(Boolean value) {
        if (value == null) fields.remove(CTS_Field_Enum.STRIKE);
        else fields.put(CTS_Field_Enum.STRIKE, value);
        return this;
    }

    public CascadingFontStyle setUnderline(Boolean value) {
        if (value == null) fields.remove(CTS_Field_Enum.UNDERLINE);
        else fields.put(CTS_Field_Enum.UNDERLINE, value);
        return this;
    }

    /**
     * Gets a boolean font style field by enum key. Supports BOLD, ITALIC, UNDERLINE, STRIKE.
     * Returns null if not set (inherit from parent).
     */
    public Boolean getBooleanField(CTS_Field_Enum field) {
        return (Boolean) fields.get(field);
    }

    /**
     * Sets a boolean font style field by enum key. Supports BOLD, ITALIC, UNDERLINE, STRIKE.
     * Pass null to clear the override (inherit from parent).
     */
    public CascadingFontStyle setBooleanField(CTS_Field_Enum field, Boolean value) {
        if (value == null) fields.remove(field);
        else fields.put(field, value);
        return this;
    }

    // --- Utility ---

    public boolean isEmpty() {
        return fields.isEmpty();
    }

    public boolean isComplete() {
        return fields.size() == allFontStyleFields.size();
    }

    void set(CTS_Field field) {
        fields.put(field.fieldType(), field.value());
    }

    public FontStyle buildFontStyle() {
        return new FontStyle(
                getFontName() != null ? getFontName() : "Segoe UI",
                getSize() != null ? getSize() : 12,
                getBold() != null && getBold(),
                getItalic() != null && getItalic(),
                getUnderline() != null && getUnderline(),
                getStrike() != null && getStrike()
        );
    }

    public FontStyle buildFromParent(FontStyle parent) {

        if (isEmpty()) {
            return parent;
        }

        return new FontStyle(
                getFontName() != null ? getFontName() : parent.name(),
                getSize() != null ? getSize() : parent.size(),
                getBold() != null ? getBold() : parent.isBold(),
                getItalic() != null ? getItalic() : parent.isItalic(),
                getUnderline() != null ? getUnderline() : parent.isUnderline(),
                getStrike() != null ? getStrike() : parent.isStrikethrough()
        );
    }

}
