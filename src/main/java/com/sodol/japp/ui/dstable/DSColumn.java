package com.sodol.japp.ui.dstable;

import java.util.Comparator;

/**
 * Column definition for DSTable.
 */
public class DSColumn {
    private final Enum<?> id;
    private final String name;
    private final DSColumnType type;
    private final int width;
    private final boolean editable;
    private final String[] comboItems;
    private final Comparator<Object> comparator;
    private final boolean grabExtraSpace;

    public DSColumn(Enum<?> id, String name, DSColumnType type, int width, boolean editable, String[] comboItems, Comparator<Object> comparator) {
        this(id, name, type, width, editable, comboItems, comparator, false);
    }

    public DSColumn(Enum<?> id, String name, DSColumnType type, int width, boolean editable, String[] comboItems, Comparator<Object> comparator, boolean grabExtraSpace) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.width = width;
        this.editable = editable;
        this.comboItems = comboItems;
        this.comparator = comparator;
        this.grabExtraSpace = grabExtraSpace;
    }

    // Getters
    public Enum<?> getId() {
        return id;
    }
    public String getName() {
        return name;
    }

    public DSColumnType getType() {
        return type;
    }

    public int getWidth() {
        return width;
    }

    public String[] getComboItems() {
        return comboItems;
    }

    public boolean isEditable() {
        return editable;
    }

    public Comparator<Object> getComparator() {
        return comparator;
    }

    public boolean isGrabExtraSpace() {
        return grabExtraSpace;
    }
}
