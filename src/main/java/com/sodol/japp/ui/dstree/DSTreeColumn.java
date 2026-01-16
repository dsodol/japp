package com.sodol.japp.ui.dstree;

import java.util.Comparator;

/**
 * Column definition for DSTree.
 * Uses builder pattern for cleaner configuration.
 */
public class DSTreeColumn {
    private final Enum<?> id;
    private final String name;
    private final DSTreeColumnType type;
    private final int width;
    private boolean editable = true;
    private String[] comboItems;
    private Comparator<Object> comparator;

    public DSTreeColumn(Enum<?> id, String name, DSTreeColumnType type, int width) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.width = width;
    }

    public DSTreeColumn editable(boolean editable) {
        this.editable = editable;
        return this;
    }

    public DSTreeColumn comboItems(String[] items) {
        this.comboItems = items;
        return this;
    }

    public DSTreeColumn comparator(Comparator<Object> comparator) {
        this.comparator = comparator;
        return this;
    }

    public Enum<?> getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public DSTreeColumnType getType() {
        return type;
    }

    public int getWidth() {
        return width;
    }

    public boolean isEditable() {
        return editable;
    }

    public String[] getComboItems() {
        return comboItems;
    }

    public Comparator<Object> getComparator() {
        return comparator;
    }
}
