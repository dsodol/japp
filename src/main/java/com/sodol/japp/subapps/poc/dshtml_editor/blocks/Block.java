package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Abstract base class for all blocks in the DSHTML document tree.
 *
 * <p>Each block:
 * <ul>
 *   <li>Has a unique ID (preserved from source or auto-generated)</li>
 *   <li>Has a parent reference and position relative to parent</li>
 *   <li>Computes its own layout via {@link #layout(LayoutContext)}</li>
 *   <li>Renders itself via {@link #render(RenderContext)}</li>
 * </ul>
 */
public abstract class Block {

    /** Unique block ID (from source element or auto-generated) */
    protected String id;

    /** Parent block in the tree (null for root DocumentBlock) */
    protected Block parent;

    /**
     * Construct a block with its parent.
     * Parent is required (except for DocumentBlock which passes null).
     *
     * @param parent the parent block, or null for root
     */
    protected Block(Block parent) {
        this.parent = parent;
    }

    /** Position relative to parent */
    protected int x;
    protected int y;

    /** Computed dimensions after layout */
    protected int width;
    protected int height;

    /**
     * Compute layout for this block.
     * Sets x, y, width, height based on context.
     *
     * @param ctx layout context with measurer, wrapper, available width
     */
    public abstract void layout(LayoutContext ctx);

    /**
     * Render this block to the canvas.
     *
     * @param ctx render context with canvas and translation offset
     */
    public abstract void render(RenderContext ctx);

    /**
     * Returns true if this block implements StructuralBlock interface.
     * Structural blocks contain children and stack them vertically.
     */
    public boolean isStructural() {
        return this instanceof StructuralBlock;
    }

    /**
     * Returns true if this block is a TextBlock.
     * Text blocks contain inline content.
     */
    public boolean isText() {
        return this instanceof TextBlock;
    }

    /**
     * Get display name for debugging/formatting.
     */
    public abstract String getDisplayName();

    // === Accessors ===

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    /**
     * Get the next auto-generated ID from the document root.
     * Blocks ask their parent, which delegates up to DocumentBlock.
     *
     * @return next ID as string (plain number)
     */
    public String getNextId() {
        return parent.getNextId();
    }

    public Block getParent() {
        return parent;
    }

    public void setParent(Block parent) {
        this.parent = parent;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    /**
     * Get absolute X position by walking up the tree.
     */
    public int getAbsoluteX() {
        int absX = x;
        Block p = parent;
        while (p != null) {
            absX += p.x;
            p = p.parent;
        }
        return absX;
    }

    /**
     * Get absolute Y position by walking up the tree.
     */
    public int getAbsoluteY() {
        int absY = y;
        Block p = parent;
        while (p != null) {
            absY += p.y;
            p = p.parent;
        }
        return absY;
    }

    // === Height Change Notification ===

    /**
     * Notify this block that a child's height has changed.
     *
     * <p>Recalculates own height from children. If own height changed,
     * notifies parent. This creates a propagation chain that stops
     * when a block's height doesn't change (optimization).
     */
    public void onChildHeightChanged() {
        int oldHeight = this.height;
        recalculateHeight();
        if (this.height != oldHeight && parent != null) {
            parent.onChildHeightChanged();
        }
    }

    /**
     * Recalculate this block's height from its children.
     *
     * <p>Default implementation does nothing. Override in subclasses
     * that contain children (StructuralBlockBase, SoftParagraphBlock).
     */
    protected void recalculateHeight() {
        // Default: no children, height unchanged
    }
}
