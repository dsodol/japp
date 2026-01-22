package com.sodol.win_gui.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A control that can contain child controls.
 * Manages child lifecycle (adding, removing, disposing).
 */
public abstract class WinContainer extends WinControl {

    protected List<WinControl> children = new ArrayList<>();
    protected int nextControlId = 100;

    public WinContainer(String text, int x, int y, int width, int height) {
        super(text, x, y, width, height);
    }

    /**
     * Add a control as a child of this container.
     * Sets up parent relationship and creates the control.
     */
    public void addControl(WinControl control) {
        control.controlId = nextControlId++;
        control.parent = this;
        children.add(control);
        control.create();
    }

    /**
     * Remove a control from this container.
     * Does NOT dispose the control.
     */
    public void removeControl(WinControl control) {
        children.remove(control);
        control.parent = null;
    }

    /**
     * Get all child controls.
     */
    public List<WinControl> getChildren() {
        return new ArrayList<>(children);  // Return copy
    }

    /**
     * Allocate a unique control ID for child controls.
     */
    public int allocateControlId() {
        return nextControlId++;
    }

    /**
     * Dispose this container and all children.
     * Children are disposed first, then this container.
     */
    @Override
    public void dispose() {
        if (isDisposed()) {
            return;
        }

        // Dispose children first (in reverse order)
        for (int i = children.size() - 1; i >= 0; i--) {
            WinControl child = children.get(i);
            child.dispose();
        }
        children.clear();

        // Then dispose self
        super.dispose();
    }

    /**
     * Dispatch WM_COMMAND to the appropriate child control.
     */
    protected void dispatchCommand(long wParam, long lParam) {
        int controlId = (int) (wParam & 0xFFFF);
        int notificationCode = (int) ((wParam >> 16) & 0xFFFF);

        for (WinControl child : children) {
            if (child.controlId == controlId) {
                child.handleCommand(notificationCode);
                return;
            }
        }
    }

    // ============ Font/color change with cascade ============

    /**
     * Set font data and cascade to inheriting children.
     * Creates new Font, applies to self and children, then disposes old Font.
     */
    @Override
    public void setFontData(FontData newFontData) {
        Font oldFont = this.font;

        // Create new font
        this.fontData = newFontData;
        this.font = new Font(newFontData, getArena());

        // Apply to self
        applyFont();

        // Cascade to children that inherit (font == null)
        cascadeFontToChildren();

        // Now safe to dispose old font
        if (oldFont != null) {
            oldFont.dispose();
        }
    }

    /**
     * Cascade font changes to children that inherit.
     */
    protected void cascadeFontToChildren() {
        for (WinControl child : children) {
            if (child.font == null) {  // Child inherits font
                child.applyFont();
                if (child instanceof WinContainer container) {
                    container.cascadeFontToChildren();
                }
            }
        }
    }
}
