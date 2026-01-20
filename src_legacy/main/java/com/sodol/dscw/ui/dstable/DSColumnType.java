package com.sodol.dscw.ui.dstable;

/**
 * Column types for DSTable.
 */
public enum DSColumnType {
    /** Plain text, editable via Text widget */
    TEXT,
    
    /** Dropdown selection via CCombo */
    COMBO,
    
    /** Boolean toggle on click */
    CHECKBOX,
    
    /** Numeric text, validated */
    INTEGER
}
