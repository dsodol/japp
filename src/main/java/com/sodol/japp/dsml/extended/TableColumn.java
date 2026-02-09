package com.sodol.japp.dsml.extended;

/**
 * Column metadata for a Table. Not a block — owned by Table.
 * <p>
 * Holds preferred width, computed min width, and actual width.
 * Actual width = max(preferredWidth, minWidth).
 * <p>
 * Alignment comes from markdown column separator syntax (e.g. |:---| left, |:---:| center).
 */
public class TableColumn {

    public enum Alignment {LEFT, CENTER, RIGHT}

    protected int preferredWidth;
    protected int minWidth;
    protected int actualWidth;
    protected Alignment alignment;

    public TableColumn() {
        this.alignment = Alignment.LEFT;
    }

    public TableColumn(Alignment alignment) {
        this.alignment = alignment;
    }

    public void computeActualWidth() {
        actualWidth = Math.max(preferredWidth, minWidth);
    }

    public int getPreferredWidth() {
        return preferredWidth;
    }

    public void setPreferredWidth(int preferredWidth) {
        this.preferredWidth = preferredWidth;
    }

    public int getMinWidth() {
        return minWidth;
    }

    public void setMinWidth(int minWidth) {
        this.minWidth = minWidth;
    }

    public int getActualWidth() {
        return actualWidth;
    }

    public Alignment getAlignment() {
        return alignment;
    }

    public void setAlignment(Alignment alignment) {
        this.alignment = alignment;
    }
}
