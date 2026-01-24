package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.Char;
import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;
import com.sodol.japp.subapps.poc.dshtml_editor.Line;
import com.sodol.japp.ui.DS_Canvas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Root block of the document tree.
 *
 * <p>Holds CSS styles, border settings, and contains top-level structural blocks.
 * Child blocks delegate border setting queries to this root.
 *
 * <p><b>Owns the canonical List&lt;Line&gt;</b> — the single source of truth for
 * the rendered document. SoftParagraphBlocks hold references (indices) into this list.
 */
public class DocumentBlock extends StructuralBlockBase {

    /** CSS styles: selector → FontProps */
    private final Map<String, FontProps> styles = new HashMap<>();

    /**
     * THE canonical line list — single source of truth.
     * Built during layout by collecting from all SoftParagraphBlocks.
     * Lines have ABSOLUTE positions (relative to document root).
     */
    private final List<Line> canonicalLines = new ArrayList<>();

    // === Border settings (set by editor, queried by child blocks) ===
    private boolean showBorders = false;
    private int borderIndent = 30;
    private int borderRightMargin = 5;
    private int labelFontHeight = 16;
    private int borderBottomMargin = 5;
    private DS_Canvas.FontRef labelFont;

    @Override
    public String getLabel() {
        return "DOC";
    }

    /**
     * Get CSS styles map.
     */
    public Map<String, FontProps> getStyles() {
        return styles;
    }

    /**
     * Set all styles at once.
     */
    public void setStyles(Map<String, FontProps> styles) {
        this.styles.clear();
        this.styles.putAll(styles);
    }

    /**
     * Get font for a selector, falling back to "body" if not found.
     */
    public FontProps getFont(String selector) {
        FontProps font = styles.get(selector);
        if (font == null) {
            font = styles.get("body");
        }
        return font;
    }

    @Override
    public void layout(LayoutContext ctx) {
        // Clear canonical list from previous layout
        canonicalLines.clear();

        // When borders shown, apply margins (asymmetric: wide left for label, narrow right)
        int topMargin = isShowBorders() ? getLabelFontHeight() : ctx.getMarginTop();
        int leftMargin = isShowBorders() ? getBorderIndent() : 0;
        int rightMargin = isShowBorders() ? getBorderRightMargin() : 0;
        int bottomMargin = isShowBorders() ? getBorderBottomMargin() : ctx.getMarginTop();

        // Children get reduced width when borders shown (asymmetric margins)
        LayoutContext childCtx = isShowBorders()
                ? ctx.withWidth(ctx.getAvailableWidth() - leftMargin - rightMargin)
                : ctx;

        int childY = topMargin;

        for (Block child : children) {
            child.x = leftMargin;
            child.y = childY;
            child.layout(childCtx);
            childY += child.height + getSpacingAfter(child);
        }

        this.width = ctx.getAvailableWidth();
        this.height = childY + bottomMargin;

        // Build canonical line list with absolute positions
        // SPBs get assigned their index ranges into this list
        buildCanonicalLines(this, 0, 0);
    }

    /**
     * Build canonical line list by collecting from all SoftParagraphBlocks.
     * Assigns index ranges to SPBs so they can reference their portion.
     */
    private void buildCanonicalLines(Block block, int offsetX, int offsetY) {
        int absX = offsetX + block.x;
        int absY = offsetY + block.y;

        if (block instanceof SoftParagraphBlock spb) {
            int startIndex = canonicalLines.size();

            // Collect lines, adjusting to absolute positions
            for (Line line : spb.getLocalLines()) {
                List<Char> adjustedChars = new ArrayList<>(line.chars.size());
                for (Char c : line.chars) {
                    Char adjusted = new Char(
                            c.codepoint, c.x + absX, c.width,
                            c.ascent, c.descent, c.font, c.bold, c.italic, c.owner
                    );
                    adjustedChars.add(adjusted);
                }
                Line adjustedLine = new Line(
                        line.y + absY, line.height, line.maxAscent,
                        line.spacingAfter, adjustedChars
                );
                canonicalLines.add(adjustedLine);
            }

            int endIndex = canonicalLines.size();
            spb.setCanonicalLineRange(startIndex, endIndex);
        }

        // Recurse into children
        if (block instanceof StructuralBlock sb) {
            for (Block child : sb.getChildren()) {
                buildCanonicalLines(child, absX, absY);
            }
        }
        if (block instanceof TextBlock tb) {
            for (Block child : tb.getChildren()) {
                buildCanonicalLines(child, absX, absY);
            }
        }
    }

    @Override
    public int getSpacingAfter(Block child) {
        return 8;  // Default spacing between top-level blocks
    }

    // === Canonical line list access ===

    /**
     * Get the canonical line list — THE single source of truth.
     *
     * <p>This list contains all lines with absolute positions (relative to document root).
     * Built during layout. SoftParagraphBlocks reference portions of this list by index.
     *
     * @return unmodifiable view of canonical lines
     */
    public List<Line> getAllLines() {
        return Collections.unmodifiableList(canonicalLines);
    }

    /**
     * Get canonical lines for rendering.
     * Same as getAllLines() but named for clarity in render context.
     */
    public List<Line> getCanonicalLines() {
        return canonicalLines;
    }

    // === Border settings implementation (root provides real values) ===

    @Override
    public boolean isShowBorders() {
        return showBorders;
    }

    public void setShowBorders(boolean showBorders) {
        this.showBorders = showBorders;
    }

    @Override
    public int getBorderIndent() {
        return borderIndent;
    }

    public void setBorderIndent(int borderIndent) {
        this.borderIndent = borderIndent;
    }

    @Override
    public int getBorderRightMargin() {
        return borderRightMargin;
    }

    public void setBorderRightMargin(int borderRightMargin) {
        this.borderRightMargin = borderRightMargin;
    }

    @Override
    public int getLabelFontHeight() {
        return labelFontHeight;
    }

    public void setLabelFontHeight(int labelFontHeight) {
        this.labelFontHeight = labelFontHeight;
    }

    @Override
    public int getBorderBottomMargin() {
        return borderBottomMargin;
    }

    public void setBorderBottomMargin(int borderBottomMargin) {
        this.borderBottomMargin = borderBottomMargin;
    }

    @Override
    public DS_Canvas.FontRef getLabelFont() {
        return labelFont;
    }

    public void setLabelFont(DS_Canvas.FontRef labelFont) {
        this.labelFont = labelFont;
    }
}
