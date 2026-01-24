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

    // ========================================================================
    // CARET
    // ========================================================================

    /** Caret position: line index into canonicalLines */
    private int caretLine = 0;

    /** Caret position: character offset within line (boundary position) */
    private int caretOffset = 0;

    /**
     * Simple record for caret screen position.
     */
    public record CaretPosition(int x, int y, int height) {}

    public int getCaretLine() {
        return caretLine;
    }

    public int getCaretOffset() {
        return caretOffset;
    }

    /**
     * Set caret position with bounds checking.
     */
    public void setCaretPosition(int line, int offset) {
        List<Line> lines = canonicalLines;
        if (lines.isEmpty()) {
            this.caretLine = 0;
            this.caretOffset = 0;
            return;
        }
        this.caretLine = Math.max(0, Math.min(line, lines.size() - 1));
        Line currentLine = lines.get(this.caretLine);
        this.caretOffset = Math.max(0, Math.min(offset, currentLine.chars.size()));
    }

    /**
     * Get caret screen coordinates (x, y, height) for rendering.
     * Returns null if no lines exist.
     */
    public CaretPosition getCaretScreenPosition() {
        List<Line> lines = canonicalLines;
        if (lines.isEmpty()) return null;

        // Clamp caret line to valid range
        int lineIdx = Math.max(0, Math.min(caretLine, lines.size() - 1));
        Line line = lines.get(lineIdx);

        int x;
        if (line.chars.isEmpty()) {
            // Empty line - use a default X (e.g., left margin area)
            x = 50;  // Approximate content start
        } else if (caretOffset <= 0) {
            // Before first char
            x = line.chars.get(0).x;
        } else if (caretOffset >= line.chars.size()) {
            // After last char
            Char lastChar = line.chars.get(line.chars.size() - 1);
            x = lastChar.x + lastChar.width;
        } else {
            // Between chars - position at left edge of char at offset
            x = line.chars.get(caretOffset).x;
        }

        int y = line.y;  // Top of line (absolute)
        int height = line.height;

        return new CaretPosition(x, y, height);
    }

    // === Caret Navigation ===

    public void moveCaretLeft() {
        if (caretOffset > 0) {
            caretOffset--;
        } else if (caretLine > 0) {
            // Wrap to end of previous line
            caretLine--;
            Line prevLine = canonicalLines.get(caretLine);
            caretOffset = prevLine.chars.size();
        }
    }

    public void moveCaretRight() {
        List<Line> lines = canonicalLines;
        if (lines.isEmpty()) return;

        Line currentLine = lines.get(caretLine);
        if (caretOffset < currentLine.chars.size()) {
            caretOffset++;
        } else if (caretLine < lines.size() - 1) {
            // Wrap to start of next line
            caretLine++;
            caretOffset = 0;
        }
    }

    public void moveCaretUp() {
        if (caretLine > 0) {
            int targetX = getCaretX();
            caretLine--;
            caretOffset = findOffsetForX(caretLine, targetX);
        }
    }

    public void moveCaretDown() {
        List<Line> lines = canonicalLines;
        if (caretLine < lines.size() - 1) {
            int targetX = getCaretX();
            caretLine++;
            caretOffset = findOffsetForX(caretLine, targetX);
        }
    }

    public void moveCaretToLineStart() {
        caretOffset = 0;
    }

    public void moveCaretToLineEnd() {
        List<Line> lines = canonicalLines;
        if (!lines.isEmpty() && caretLine < lines.size()) {
            caretOffset = lines.get(caretLine).chars.size();
        }
    }

    public void moveCaretToDocumentStart() {
        caretLine = 0;
        caretOffset = 0;
    }

    public void moveCaretToDocumentEnd() {
        List<Line> lines = canonicalLines;
        if (!lines.isEmpty()) {
            caretLine = lines.size() - 1;
            caretOffset = lines.get(caretLine).chars.size();
        }
    }

    /**
     * Get current caret X position (for vertical movement).
     */
    private int getCaretX() {
        CaretPosition pos = getCaretScreenPosition();
        return pos != null ? pos.x() : 0;
    }

    /**
     * Find best character offset for a target X coordinate on a given line.
     * Used for up/down navigation to maintain horizontal position.
     */
    private int findOffsetForX(int lineIndex, int targetX) {
        Line line = canonicalLines.get(lineIndex);
        if (line.chars.isEmpty()) return 0;

        // Find closest boundary position
        int bestOffset = 0;
        int bestDistance = Math.abs(line.chars.get(0).x - targetX);

        for (int i = 0; i < line.chars.size(); i++) {
            Char c = line.chars.get(i);
            // Check right edge of this char (= left edge of position i+1)
            int rightEdge = c.x + c.width;
            int distance = Math.abs(rightEdge - targetX);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestOffset = i + 1;
            }
        }
        return bestOffset;
    }

    // === Hit Testing ===

    /**
     * Set caret position from document coordinates (scroll offset already applied).
     *
     * @param docX X coordinate in document space
     * @param docY Y coordinate in document space
     */
    public void setCaretFromDocumentPosition(int docX, int docY) {
        List<Line> lines = canonicalLines;
        if (lines.isEmpty()) return;

        // Find line containing Y coordinate
        int targetLine = 0;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            int lineBottom = line.y + line.height + line.spacingAfter;
            if (docY < lineBottom) {
                targetLine = i;
                break;
            }
            targetLine = i;  // Default to last line if click is below
        }

        caretLine = targetLine;
        caretOffset = findOffsetForX(targetLine, docX);
    }
}
