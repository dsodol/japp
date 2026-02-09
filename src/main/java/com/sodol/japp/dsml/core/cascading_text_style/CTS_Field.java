package com.sodol.japp.dsml.core.cascading_text_style;

public record CTS_Field(CTS_Field_Enum fieldType, Object value) {
    public boolean isFontStyleField() {
        return CascadingFontStyle.allFontStyleFields.contains(fieldType);
    }

};
