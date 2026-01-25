package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.ui.DS_Canvas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Abstract base class for pure structural blocks.
 *
 * <p>Provides default implementation of:
 * <ul>
 *   <li>Child management (add, get)</li>
 *   <li>Vertical stacking layout</li>
 *   <li>Recursive rendering with optional block borders</li>
 *   <li>Border settings delegation to parent (DocumentBlock provides real values)</li>
 * </ul>
 *
 * <p>Subclasses: DocumentBlock, DivBlock, ParagraphBlock, HeadingBlock, BlockquoteBlock
 */
public abstract class StructuralBlockBase extends Block implements StructuralBlock {

    protected final List<Block> children = new ArrayList<>();

    /**
     * Construct a structural block with its parent.
     *
     * @param parent the parent block, or null for DocumentBlock
     */
    protected StructuralBlockBase(Block parent) {
        super(parent);
    }

    @Override
    public List<Block> getChildren() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public void addChild(Block child) {
        children.add(child);
        // Parent already set in child's constructor
    }

    @Override
    public void addChildAt(int index, Block child) {
        children.add(index, child);
        // Parent already set in child's constructor
    }

    @Override
    public void removeChildAt(int index) {
        children.remove(index);
        // Note: removed block keeps its parent reference (for potential re-parenting)
    }

    @Override
    public int indexOfChild(Block child) {
        return children.indexOf(child);
    }

    // === Border settings delegation (walk up to DocumentBlock) ===

    @Override
    public boolean isShowBorders() {
        return ((StructuralBlock) parent).isShowBorders();
    }

    @Override
    public int getBorderIndent() {
        return ((StructuralBlock) parent).getBorderIndent();
    }

    @Override
    public int getLabelFontHeight() {
        return ((StructuralBlock) parent).getLabelFontHeight();
    }

    @Override
    public int getBorderBottomMargin() {
        return ((StructuralBlock) parent).getBorderBottomMargin();
    }

    @Override
    public int getBorderRightMargin() {
        return ((StructuralBlock) parent).getBorderRightMargin();
    }

    @Override
    public DS_Canvas.FontRef getLabelFont() {
        return ((StructuralBlock) parent).getLabelFont();
    }

    // === Layout ===

    /**
     * Default layout: stack children vertically.
     * When block borders are enabled, reserves margin space around content.
     */
    @Override
    public void layout(LayoutContext ctx) {
        if (isShowBorders()) {
            layoutWithBorders(ctx);
        } else {
            layoutWithoutBorders(ctx);
        }
    }

    private void layoutWithoutBorders(LayoutContext ctx) {
        int childY = 0;

        for (Block child : children) {
            child.x = 0;
            child.y = childY;
            child.layout(ctx);
            childY += child.height + getSpacingAfter(child);
        }

        this.width = ctx.getAvailableWidth();
        this.height = childY;
    }

    private void layoutWithBorders(LayoutContext ctx) {
        int topMargin = getLabelFontHeight();
        int leftMargin = getBorderIndent();
        int rightMargin = getBorderRightMargin();
        int bottomMargin = getBorderBottomMargin();

        // Children get reduced width (asymmetric: wide left for label, narrow right)
        int childWidth = ctx.getAvailableWidth() - leftMargin - rightMargin;
        LayoutContext childCtx = ctx.withWidth(childWidth);

        // Stack children starting after top margin
        int childY = topMargin;

        for (Block child : children) {
            child.x = leftMargin;
            child.y = childY;
            child.layout(childCtx);
            childY += child.height + getSpacingAfter(child);
        }

        this.width = ctx.getAvailableWidth();
        this.height = childY + bottomMargin;
    }

    // === Render ===

    /**
     * Default render: draw block border if enabled, then render children.
     */
    @Override
    public void render(RenderContext ctx) {
        if (isShowBorders()) {
            drawBorder(ctx);
        }

        for (Block child : children) {
            child.render(ctx.translated(child.x, child.y));
        }
    }

    /**
     * Draw block border with label. Uses settings from parent chain.
     */
    private void drawBorder(RenderContext ctx) {
        ctx.drawBlockBorder(this, getLabel(), getLabelFont());
    }

    @Override
    public String getDisplayName() {
        return getClass().getSimpleName();
    }

    // === Height Recalculation ===

    /**
     * Recalculate height from children without re-running their layout.
     *
     * <p>Also updates child Y positions since preceding siblings may have
     * changed height. This is necessary for correct rendering after edits.
     */
    @Override
    protected void recalculateHeight() {
        if (isShowBorders()) {
            recalculateHeightWithBorders();
        } else {
            recalculateHeightWithoutBorders();
        }
    }

    private void recalculateHeightWithoutBorders() {
        int childY = 0;
        for (Block child : children) {
            child.y = childY;
            childY += child.height + getSpacingAfter(child);
        }
        this.height = childY;
    }

    private void recalculateHeightWithBorders() {
        int topMargin = getLabelFontHeight();
        int leftMargin = getBorderIndent();
        int bottomMargin = getBorderBottomMargin();

        int childY = topMargin;
        for (Block child : children) {
            child.x = leftMargin;
            child.y = childY;
            childY += child.height + getSpacingAfter(child);
        }
        this.height = childY + bottomMargin;
    }
}
