package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.ui.DS_Canvas;

import java.util.List;

/**
 * Interface for blocks that contain children.
 *
 * <p>Structural blocks are containers that stack children vertically.
 * The interface allows {@link SoftParagraphBlock} to be both a TextBlock
 * (by inheritance) and structural (by implementing this interface).
 *
 * <p>Also provides settings for block border rendering. Default implementations
 * delegate to parent; DocumentBlock provides the actual values.
 */
public interface StructuralBlock {

    /**
     * Get label for block border display (e.g., "P", "H1", "DIV").
     */
    String getLabel();

    /**
     * Get children of this block.
     */
    List<Block> getChildren();

    /**
     * Add a child block at the end.
     */
    void addChild(Block child);

    /**
     * Add a child block at a specific index.
     */
    void addChildAt(int index, Block child);

    /**
     * Remove a child block at a specific index.
     */
    void removeChildAt(int index);

    /**
     * Get the index of a child block.
     *
     * @return index of the child, or -1 if not found
     */
    int indexOfChild(Block child);

    /**
     * Get spacing after a child block.
     * Override to customize spacing between children.
     */
    default int getSpacingAfter(Block child) {
        return 0;
    }

    // === Border settings (delegate to parent, DocumentBlock provides values) ===

    /**
     * Check if block borders should be shown.
     */
    boolean isShowBorders();

    /**
     * Get left indent for block borders (default 30px).
     * Space reserved for block label.
     */
    int getBorderIndent();

    /**
     * Get right margin for block borders (default 5px).
     * Separate from left indent to allow asymmetric layout.
     */
    int getBorderRightMargin();

    /**
     * Get top margin for block borders (based on label font height).
     */
    int getLabelFontHeight();

    /**
     * Get bottom margin for block borders (default 5px).
     */
    int getBorderBottomMargin();

    /**
     * Get font reference for drawing block labels.
     */
    DS_Canvas.FontRef getLabelFont();
}
