package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Blockquote block ({@code <blockquote>}).
 *
 * <p>Renders with left indent and optional left border.
 */
public class BlockquoteBlock extends StructuralBlockBase {

    public BlockquoteBlock(Block parent) {
        super(parent);
    }

    private static final int INDENT = 20;
    private static final int BORDER_WIDTH = 3;
    private static final int BORDER_COLOR = 0xB4B4B4;  // Light gray

    @Override
    public String getLabel() {
        return "QUOTE";
    }

    @Override
    public void layout(LayoutContext ctx) {
        // Layout children with reduced width
        LayoutContext indentedCtx = ctx.withWidth(ctx.getAvailableWidth() - INDENT * 2);

        int childY = 0;
        for (Block child : children) {
            child.x = INDENT;
            child.y = childY;
            child.layout(indentedCtx);
            childY += child.height + getSpacingAfter(child);
        }

        this.width = ctx.getAvailableWidth();
        this.height = childY;
    }

    @Override
    public void render(RenderContext ctx) {
        // Draw left border
        ctx.fillRect(0, 0, BORDER_WIDTH, height, BORDER_COLOR);

        // Draw block border if enabled (query parent chain)
        if (isShowBorders()) {
            ctx.drawBlockBorder(this, getLabel(), getLabelFont());
        }

        // Render children
        for (Block child : children) {
            child.render(ctx.translated(child.x, child.y));
        }
    }

    @Override
    public int getSpacingAfter(Block child) {
        return 8;
    }
}
