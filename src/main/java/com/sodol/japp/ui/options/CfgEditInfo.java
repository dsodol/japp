package com.sodol.japp.ui.options;

import java.util.LinkedHashMap;

/**
 * Tree representation of a DS_Cfg object for editing.
 * Maps field names to their FieldEditInfo.
 * 
 * LinkedHashMap preserves insertion order, so fields appear
 * in the same order they are declared in the class.
 */
public class CfgEditInfo extends LinkedHashMap<String, FieldEditInfo> {
    
    private final Object sourceObject;
    
    public CfgEditInfo(Object sourceObject) {
        this.sourceObject = sourceObject;
    }
    
    /**
     * The original DS_Cfg object this edit info was created from.
     */
    public Object getSourceObject() {
        return sourceObject;
    }
    
    /**
     * Returns true if any field has been modified.
     */
    public boolean hasModifications() {
        for (FieldEditInfo info : values()) {
            if (info.isModified()) {
                return true;
            }
            if (info.isNested() && info.getNestedInfo() != null) {
                if (info.getNestedInfo().hasModifications()) {
                    return true;
                }
            }
        }
        return false;
    }
}
