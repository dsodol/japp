package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.Char;
import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;
import com.sodol.japp.subapps.poc.dshtml_editor.Line;
import com.sodol.japp.subapps.poc.dshtml_editor.MeasuredChar;
import com.sodol.japp.ui.DS_Canvas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Hybrid block: extends TextBlock but implements StructuralBlock.
 *
 * <p>SoftParagraphBlock represents an inline flow unit created by line breaks ({@code <br>}).
 * Within a hard paragraph ({@code <p>}), there can be multiple soft paragraphs.
 *
 * <p>This is the key class that bridges inline and structural worlds:
 * <ul>
 *   <li>Is a TextBlock (inline nature, can be nested)</li>
 *   <li>Implements StructuralBlock (has boundaries, contains children)</li>
 *   <li>Contains other TextBlocks (Span, Bold, Italic, etc.)</li>
 *   <li>Manages word wrap for its content</li>
 *   <li>Assigns positioned characters back to contained TextBlocks</li>
 * </ul>
 */
public class SoftParagraphBlock extends TextBlock implements StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public SoftParagraphBlock(Block parent) {
        super(parent);
    }

    /** Margin from left edge */
    private static final int MARGIN_LEFT = 20;

    /** Lines produced by layout (relative positions, used to build canonical list) */
    private List<Line> localLines = new ArrayList<>();

    /** Index range into document's canonical line list */
    private int canonicalStartIndex = 0;
    private int canonicalEndIndex = 0;

    /**
     * Get local lines produced by layout (relative positions).
     * Used by DocumentBlock to build the canonical list.
     */
    public List<Line> getLocalLines() {
        return localLines;
    }

    /**
     * Set index range into document's canonical line list.
     * Called by DocumentBlock after building canonical list.
     */
    public void setCanonicalLineRange(int startIndex, int endIndex) {
        this.canonicalStartIndex = startIndex;
        this.canonicalEndIndex = endIndex;
    }

    /**
     * Get start index into canonical line list.
     */
    public int getCanonicalStartIndex() {
        return canonicalStartIndex;
    }

    /**
     * Get end index (exclusive) into canonical line list.
     */
    public int getCanonicalEndIndex() {
        return canonicalEndIndex;
    }

    @Override
    public String getLabel() {
        return "SOFT";
    }

    @Override
    public List<Block> getChildren() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public int getSpacingAfter(Block child) {
        return 0;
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

    @Override
    public String getDisplayName() {
        return "SoftParagraphBlock";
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

    /**
     * Layout: collect text from children, word wrap, build Line structures.
     * When block borders enabled, reserves margin space around content.
     *
     * <p>Produces List<Line> where each Line contains Char objects with
     * back-references to their owning TextBlocks.
     */
    @Override
    public void layout(LayoutContext ctx) {
        // Clear previous layout
        localLines.clear();
        clearAllPositionedChars();

        // Compute margins based on border mode (query parent chain)
        // Asymmetric: wide left for label, narrow right
        int topMargin = isShowBorders() ? getLabelFontHeight() : 0;
        int leftMargin = isShowBorders() ? getBorderIndent() : 0;
        int rightMargin = isShowBorders() ? getBorderRightMargin() : 0;
        int bottomMargin = isShowBorders() ? getBorderBottomMargin() : 0;

        // Step 1: Collect measured characters with source tracking
        List<MeasuredCharWithSource> allChars = collectMeasuredChars(ctx, false, false);

        if (allChars.isEmpty()) {
            this.width = ctx.getAvailableWidth();
            this.height = topMargin + bottomMargin;
            return;
        }

        // Step 2: Extract just the MeasuredChars for word wrapping
        List<MeasuredChar> chars = new ArrayList<>(allChars.size());
        for (MeasuredCharWithSource mcs : allChars) {
            chars.add(mcs.mc);
        }

        // Step 3: Word wrap (reduce width for content margin + border margins)
        int effectiveWidth = ctx.getAvailableWidth() - MARGIN_LEFT * 2 - leftMargin - rightMargin;
        List<List<MeasuredChar>> wrappedLines = ctx.getWrapper().wrap(chars, effectiveWidth);

        // Step 4: Build Line objects with positioned Chars
        int y = topMargin;
        int charIndex = 0;

        for (List<MeasuredChar> wrappedLine : wrappedLines) {
            if (wrappedLine.isEmpty()) {
                // Empty line - use default height
                y += 16 + 8;
                continue;
            }

            // Compute line metrics
            int maxAscent = 0;
            int maxDescent = 0;
            int maxExternalLeading = 0;
            for (MeasuredChar mc : wrappedLine) {
                if (mc.ascent > maxAscent) maxAscent = mc.ascent;
                if (mc.descent > maxDescent) maxDescent = mc.descent;
                if (mc.externalLeading > maxExternalLeading) maxExternalLeading = mc.externalLeading;
            }
            int lineHeight = maxAscent + maxDescent;
            int spacingAfter = Math.max(maxExternalLeading, lineHeight / 2);

            // Build Char list for this line
            List<Char> lineChars = new ArrayList<>(wrappedLine.size());
            int x = MARGIN_LEFT + leftMargin;
            for (MeasuredChar mc : wrappedLine) {
                MeasuredCharWithSource mcs = allChars.get(charIndex);
                Char c = Char.fromMeasured(mc, x, mcs.source);
                lineChars.add(c);

                // Also add to source TextBlock for backwards compatibility
                PositionedChar pc = new PositionedChar(
                        mc.codepoint, x, y + maxAscent, mc.width,
                        mc.ascent, mc.descent, mc.font
                );
                mcs.source.addPositionedChar(pc);

                x += mc.width;
                charIndex++;
            }

            // Create Line and add to local list (no Y stored - computed at render time)
            Line line = new Line(lineHeight, maxAscent, spacingAfter, lineChars);
            localLines.add(line);

            y += lineHeight + spacingAfter;
        }

        this.width = ctx.getAvailableWidth();
        this.height = y + bottomMargin;
    }

    /**
     * Render: draw block border if enabled, then draw chars.
     *
     * <p>Uses local lines with computed Y positions. The RenderContext
     * is already translated to this SPB's position via parent traversal.
     */
    @Override
    public void render(RenderContext ctx) {
        if (ctx.isShowBlockBorders()) {
            ctx.drawBlockBorder(this, getLabel(), getLabelFont());
        }

        // Set default text color
        ctx.setTextColor(0, 0, 0);

        // Draw local lines, computing Y by accumulating heights
        int lineY = 0;
        for (Line line : localLines) {
            int baseline = lineY + line.maxAscent;

            for (Char c : line.chars) {
                if (ctx.isShowCharBoxes()) {
                    ctx.drawCharBox(c, baseline);
                }
                ctx.drawChar(c, baseline);
            }

            lineY += line.height + line.spacingAfter;
        }
    }

    /**
     * Clear positioned chars from this block and all children.
     */
    private void clearAllPositionedChars() {
        positionedChars.clear();
        clearChildPositionedChars(children);
    }

    private void clearChildPositionedChars(List<Block> blocks) {
        for (Block block : blocks) {
            if (block instanceof TextBlock tb) {
                tb.clearPositionedChars();
                clearChildPositionedChars(tb.getChildren());
            }
        }
    }

    /**
     * Collect measured characters from all children with source tracking.
     */
    private List<MeasuredCharWithSource> collectMeasuredChars(LayoutContext ctx,
                                                               boolean inheritedBold,
                                                               boolean inheritedItalic) {
        List<MeasuredCharWithSource> result = new ArrayList<>();
        collectFromChildren(children, ctx, inheritedBold, inheritedItalic, result);
        return result;
    }

    private void collectFromChildren(List<Block> blocks, LayoutContext ctx,
                                     boolean bold, boolean italic,
                                     List<MeasuredCharWithSource> result) {
        for (Block block : blocks) {
            if (block instanceof TextBlock tb) {
                boolean newBold = bold || tb.addsBold();
                boolean newItalic = italic || tb.addsItalic();

                // If this TextBlock has direct text, measure it
                String text = tb.getText();
                if (text != null && !text.isEmpty()) {
                    List<MeasuredChar> measured = ctx.measureText(text, tb.getFont(), newBold, newItalic);
                    for (MeasuredChar mc : measured) {
                        result.add(new MeasuredCharWithSource(mc, tb));
                    }
                }

                // Recurse into children
                collectFromChildren(tb.getChildren(), ctx, newBold, newItalic, result);
            }
        }
    }

    /**
     * Helper class to track which TextBlock a MeasuredChar came from.
     */
    private static class MeasuredCharWithSource {
        final MeasuredChar mc;
        final TextBlock source;

        MeasuredCharWithSource(MeasuredChar mc, TextBlock source) {
            this.mc = mc;
            this.source = source;
        }
    }

    // ========================================================================
    // BOLD EDITING
    // ========================================================================

    /**
     * Apply bold formatting to a range within a source TextBlock.
     * The source must be a direct child of this SoftParagraphBlock.
     *
     * <p>Splits the source into up to 3 parts:
     * <ul>
     *   <li>Before text (if startOffset > 0)</li>
     *   <li>Bold-wrapped selected text</li>
     *   <li>After text (if endOffset < text length)</li>
     * </ul>
     *
     * <p>Handles re-layout and caret/selection update.
     *
     * @param source the TextBlock to split
     * @param startOffset start character offset within source's text
     * @param endOffset end character offset (exclusive) within source's text
     */
    public void applyBold(TextBlock source, int startOffset, int endOffset) {
        String text = source.getText();
        if (text == null || text.isEmpty()) {
            log.warn("applyBold: source has no text");
            return;
        }

        FontProps font = source.getFont();

        // Find index of source in children
        int sourceIndex = children.indexOf(source);
        if (sourceIndex < 0) {
            log.warn("applyBold: source not a direct child");
            return;
        }

        // Validate offsets
        if (startOffset < 0 || endOffset > text.length() || startOffset >= endOffset) {
            log.warn("applyBold: invalid offsets [{}, {}) for text length {}",
                    startOffset, endOffset, text.length());
            return;
        }

        // Remove source from children list (it keeps its parent reference)
        children.remove(sourceIndex);

        // Create replacement blocks (parent set in constructor)
        int insertIndex = sourceIndex;
        BoldBlock boldBlock = null;

        // Before (if non-empty)
        if (startOffset > 0) {
            SpanBlock before = new SpanBlock(this, font);
            before.setText(text.substring(0, startOffset));
            before.setId(before.getNextId());
            children.add(insertIndex++, before);
        }

        // Bold wrapper with inner span
        boldBlock = new BoldBlock(this);
        boldBlock.setFont(font);
        boldBlock.setId(boldBlock.getNextId());
        SpanBlock inner = new SpanBlock(boldBlock, font);
        inner.setText(text.substring(startOffset, endOffset));
        inner.setId(inner.getNextId());
        boldBlock.addChild(inner);
        children.add(insertIndex++, boldBlock);

        // After (if non-empty)
        if (endOffset < text.length()) {
            SpanBlock after = new SpanBlock(this, font);
            after.setText(text.substring(endOffset));
            after.setId(after.getNextId());
            children.add(insertIndex, after);
        }

        // Re-layout entire document
        DocumentBlock doc = findDocumentBlock();
        if (doc != null) {
            doc.fullRelayout();

            // Update caret to end of bolded text, clear selection
            positionCaretAfterBlock(boldBlock, doc);
            doc.clearSelection();
        }
    }

    /**
     * Find the DocumentBlock by walking up the parent chain.
     */
    private DocumentBlock findDocumentBlock() {
        Block current = this.getParent();
        while (current != null) {
            if (current instanceof DocumentBlock db) {
                return db;
            }
            current = current.getParent();
        }
        return null;
    }

    /**
     * Position caret after all characters in a TextBlock (and its children).
     */
    private void positionCaretAfterBlock(TextBlock block, DocumentBlock doc) {
        List<Line> lines = doc.getCanonicalLines();
        int lastLineIdx = -1;
        int lastOffset = -1;

        // Find the last char owned by this block or its children
        for (int lineIdx = 0; lineIdx < lines.size(); lineIdx++) {
            Line line = lines.get(lineIdx);
            for (int offset = 0; offset < line.chars.size(); offset++) {
                Char c = line.chars.get(offset);
                if (isOwnedByBlock(c.owner, block)) {
                    lastLineIdx = lineIdx;
                    lastOffset = offset + 1;  // Position after this char
                }
            }
        }

        if (lastLineIdx >= 0) {
            doc.setCaretPosition(lastLineIdx, lastOffset);
        }
    }

    /**
     * Check if a TextBlock is owned by another (is the block itself or a child).
     */
    private boolean isOwnedByBlock(TextBlock candidate, TextBlock owner) {
        if (candidate == owner) return true;

        // Check if candidate is a child of owner
        for (Block child : owner.getChildren()) {
            if (child instanceof TextBlock tb) {
                if (isOwnedByBlock(candidate, tb)) return true;
            }
        }
        return false;
    }
}
