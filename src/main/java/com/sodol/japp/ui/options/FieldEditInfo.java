package com.sodol.japp.ui.options;

import java.lang.reflect.Field;

/**
 * Holds information about a single field for editing.
 * Acts as a buffer between the Cfg field and the UI widget.
 */
public class FieldEditInfo {
    
    private final String fieldName;
    private final String label;
    private final Class<?> type;
    private final Field field;
    private Object currentValue;
    private Object editedValue;
    private final boolean isNested;
    private CfgEditInfo nestedInfo;
    
    public FieldEditInfo(String fieldName, String label, Class<?> type, Field field, 
                         Object currentValue, boolean isNested) {
        this.fieldName = fieldName;
        this.label = label;
        this.type = type;
        this.field = field;
        this.currentValue = currentValue;
        this.editedValue = currentValue;
        this.isNested = isNested;
    }
    
    public String getFieldName() {
        return fieldName;
    }
    
    public String getLabel() {
        return label;
    }
    
    public Class<?> getType() {
        return type;
    }
    
    public Field getField() {
        return field;
    }
    
    public Object getCurrentValue() {
        return currentValue;
    }
    
    public Object getEditedValue() {
        return editedValue;
    }
    
    public void setEditedValue(Object editedValue) {
        this.editedValue = editedValue;
    }
    
    public boolean isNested() {
        return isNested;
    }
    
    public CfgEditInfo getNestedInfo() {
        return nestedInfo;
    }
    
    public void setNestedInfo(CfgEditInfo nestedInfo) {
        this.nestedInfo = nestedInfo;
    }
    
    /**
     * Returns true if the value has been modified.
     */
    public boolean isModified() {
        if (currentValue == null && editedValue == null) {
            return false;
        }
        if (currentValue == null || editedValue == null) {
            return true;
        }
        return !currentValue.equals(editedValue);
    }
}
