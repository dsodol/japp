package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;

import java.util.ArrayList;
import java.util.List;

/**
 * Abstract base class for inline text content blocks.
 *
 * <p>TextBlocks:
 * <ul>
 *   <li>Contain text content (or null for wrapper blocks like BoldBlock)</li>
 *   <li>Have resolved font from CSS</li>
 *   <li>Own their positioned characters after layout</li>
 *   <li>Can contain other TextBlocks (for nesting like {@code <b><span>text</span></b>})</li>
 * </ul>
 *
 * <p>TextBlocks don't layout/render themselves directly. The containing
 * {@link SoftParagraphBlock} coordinates word wrap and assigns positions,
 * then calls render on each TextBlock to draw its characters.
 */
public abstract class TextBlock extends Block {

    /**
     * Construct a text block with its parent.
     *
     * @param parent the parent block
     */
    protected TextBlock(Block parent) {
        super(parent);
    }

    /** Direct text content (null for container blocks like BoldBlock) */
    protected String text;

    /** Resolved font from CSS */
    protected FontProps font;

    /** Child TextBlocks (for nesting) */
    protected final List<Block> children = new ArrayList<>();

    /** Positioned characters after layout (assigned by SoftParagraphBlock) */
    protected final List<PositionedChar> positionedChars = new ArrayList<>();

    /**
     * Returns true if this block adds bold styling.
     * Override in BoldBlock.
     */
    public boolean addsBold() {
        return false;
    }

    /**
     * Returns true if this block adds italic styling.
     * Override in ItalicBlock.
     */
    public boolean addsItalic() {
        return false;
    }

    /**
     * Get direct text content.
     */
    public String getText() {
        return text;
    }

    /**
     * Set text content.
     */
    public void setText(String text) {
        this.text = text;
    }

    /**
     * Get resolved font.
     */
    public FontProps getFont() {
        return font;
    }

    /**
     * Set resolved font.
     */
    public void setFont(FontProps font) {
        this.font = font;
    }

    /**
     * Get child blocks (for nested inline elements).
     */
    public List<Block> getChildren() {
        return children;
    }

    /**
     * Add a child TextBlock.
     * Parent is already set in child's constructor.
     */
    public void addChild(Block child) {
        children.add(child);
    }

    /**
     * Get positioned characters (populated after layout).
     */
    public List<PositionedChar> getPositionedChars() {
        return positionedChars;
    }

    /**
     * Clear positioned characters (before re-layout).
     */
    public void clearPositionedChars() {
        positionedChars.clear();
    }

    /**
     * Add a positioned character (called by SoftParagraphBlock during layout).
     */
    public void addPositionedChar(PositionedChar pc) {
        positionedChars.add(pc);
    }

    /**
     * TextBlock layout is a no-op.
     * Actual positioning is done by containing SoftParagraphBlock.
     */
    @Override
    public void layout(LayoutContext ctx) {
        // No-op: SoftParagraphBlock handles text layout
    }

    /**
     * Render this block's positioned characters.
     */
    @Override
    public void render(RenderContext ctx) {
        for (PositionedChar pc : positionedChars) {
            ctx.drawChar(pc.x, pc.y, pc.codepoint, pc.font);
        }

        // Render children (for nested inline elements)
        for (Block child : children) {
            child.render(ctx);
        }
    }

    @Override
    public String getDisplayName() {
        return getClass().getSimpleName();
    }
}
