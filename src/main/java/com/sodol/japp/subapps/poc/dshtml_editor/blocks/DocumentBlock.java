package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.Char;
import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;
import com.sodol.japp.subapps.poc.dshtml_editor.Line;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo.TextChangeCommand;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo.UndoManager;
import com.sodol.japp.ui.DS_Canvas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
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
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Construct the document root block.
     * DocumentBlock is the only block with null parent.
     */
    public DocumentBlock() {
        super(null);
    }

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

    /** Last layout context - stored for re-layout during editing */
    private LayoutContext lastLayoutContext;

    /** Undo/redo manager */
    private final UndoManager undoManager = new UndoManager();

    /** Auto-increment counter for block IDs */
    private int nextIdCounter = 1;

    @Override
    public String getLabel() {
        return "DOC";
    }

    // === ID Generation ===

    /**
     * Get the next auto-generated ID.
     * DocumentBlock owns the counter; child blocks delegate here via parent chain.
     *
     * @return next ID as plain number string
     */
    @Override
    public String getNextId() {
        return String.valueOf(nextIdCounter++);
    }

    /**
     * Set the starting value for auto-generated IDs.
     * Called by BlockParser after scanning DOM for existing numeric IDs.
     *
     * @param startValue first ID to generate (should be maxFound + 1)
     */
    public void setNextIdStart(int startValue) {
        this.nextIdCounter = startValue;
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
        // Store context for re-layout during editing
        this.lastLayoutContext = ctx;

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
        buildCanonicalLines(this);
    }

    /**
     * Build canonical line list by collecting from all SoftParagraphBlocks.
     * Assigns index ranges to SPBs so they can reference their portion.
     *
     * <p>Lines are added directly (not copied) — positions remain relative
     * to their containing SPB. Absolute positions computed at render/hit-test time.
     */
    private void buildCanonicalLines(Block block) {
        if (block instanceof SoftParagraphBlock spb) {
            int startIndex = canonicalLines.size();

            // Add lines directly - positions stay relative to SPB
            canonicalLines.addAll(spb.getLocalLines());

            int endIndex = canonicalLines.size();
            spb.setCanonicalLineRange(startIndex, endIndex);
        }

        // Recurse into children
        if (block instanceof StructuralBlock sb) {
            for (Block child : sb.getChildren()) {
                buildCanonicalLines(child);
            }
        }
        if (block instanceof TextBlock tb) {
            for (Block child : tb.getChildren()) {
                buildCanonicalLines(child);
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

    // ========================================================================
    // SELECTION
    // ========================================================================

    /** Selection anchor line (-1 = no selection) */
    private int anchorLine = -1;

    /** Selection anchor offset within line */
    private int anchorOffset = -1;

    /**
     * Selection range with normalized start/end positions.
     * Start is always before or equal to end.
     */
    public record SelectionRange(int startLine, int startOffset, int endLine, int endOffset) {
        public boolean isEmpty() {
            return startLine == endLine && startOffset == endOffset;
        }
    }

    /**
     * Check if there's an active selection.
     */
    public boolean hasSelection() {
        return anchorLine >= 0;
    }

    /**
     * Clear the current selection.
     */
    public void clearSelection() {
        anchorLine = -1;
        anchorOffset = -1;
    }

    /**
     * Set the selection anchor at current caret position.
     * Call this when Shift is pressed before moving caret.
     */
    public void setAnchorAtCaret() {
        if (anchorLine < 0) {
            anchorLine = caretLine;
            anchorOffset = caretOffset;
        }
    }

    /**
     * Set the selection anchor to specific position.
     * Used by undo to restore selection state.
     */
    public void setSelectionAnchor(int line, int offset) {
        this.anchorLine = line;
        this.anchorOffset = offset;
    }

    // ========================================================================
    // UNDO/REDO
    // ========================================================================

    /**
     * Undo the last editing operation.
     *
     * @return true if undo was performed
     */
    public boolean undo() {
        return undoManager.undo();
    }

    /**
     * Redo the last undone operation.
     *
     * @return true if redo was performed
     */
    public boolean redo() {
        return undoManager.redo();
    }

    /**
     * Check if undo is available.
     */
    public boolean canUndo() {
        return undoManager.canUndo();
    }

    /**
     * Check if redo is available.
     */
    public boolean canRedo() {
        return undoManager.canRedo();
    }

    /**
     * Re-layout the SPB containing a TextBlock and rebuild canonical lines.
     * Used by TextChangeCommand after modifying text.
     */
    public void relayoutAndRebuild(TextBlock textBlock) {
        relayoutContainingSPB(textBlock);
    }

    /**
     * Full document re-layout.
     * Used by block commands after adding/removing blocks.
     */
    public void fullRelayout() {
        if (lastLayoutContext != null) {
            layout(lastLayoutContext);
        }
    }

    /**
     * Get the normalized selection range (start <= end).
     * Returns null if no selection.
     */
    public SelectionRange getSelectionRange() {
        if (anchorLine < 0) return null;

        // Determine which position is first
        boolean anchorFirst = (anchorLine < caretLine) ||
                (anchorLine == caretLine && anchorOffset <= caretOffset);

        if (anchorFirst) {
            return new SelectionRange(anchorLine, anchorOffset, caretLine, caretOffset);
        } else {
            return new SelectionRange(caretLine, caretOffset, anchorLine, anchorOffset);
        }
    }

    /**
     * Rectangle for selection highlight rendering.
     */
    public record SelectionRect(int x, int y, int width, int height) {}

    /**
     * Get rectangles for rendering selection highlight.
     * Returns empty list if no selection.
     */
    public List<SelectionRect> getSelectionRects() {
        SelectionRange sel = getSelectionRange();
        if (sel == null || sel.isEmpty()) return List.of();

        List<SelectionRect> rects = new ArrayList<>();

        for (int lineIdx = sel.startLine(); lineIdx <= sel.endLine(); lineIdx++) {
            if (lineIdx >= canonicalLines.size()) break;

            Line line = canonicalLines.get(lineIdx);
            LinePosition linePos = computeLinePosition(lineIdx);
            if (linePos == null) continue;

            // Determine selection start/end offsets for this line
            int startOff = (lineIdx == sel.startLine()) ? sel.startOffset() : 0;
            int endOff = (lineIdx == sel.endLine()) ? sel.endOffset() : line.chars.size();

            if (startOff >= endOff) continue;  // Nothing selected on this line

            // Calculate X coordinates
            int x1, x2;
            if (line.chars.isEmpty()) {
                // Empty line - draw small rectangle at margin
                x1 = linePos.blockX() + 50;
                x2 = x1 + 10;
            } else {
                // X of first selected char
                if (startOff < line.chars.size()) {
                    x1 = linePos.blockX() + line.chars.get(startOff).x;
                } else {
                    Char lastChar = line.chars.get(line.chars.size() - 1);
                    x1 = linePos.blockX() + lastChar.x + lastChar.width;
                }

                // X after last selected char
                if (endOff <= line.chars.size() && endOff > 0) {
                    Char lastSelChar = line.chars.get(endOff - 1);
                    x2 = linePos.blockX() + lastSelChar.x + lastSelChar.width;
                } else if (!line.chars.isEmpty()) {
                    Char lastChar = line.chars.get(line.chars.size() - 1);
                    x2 = linePos.blockX() + lastChar.x + lastChar.width;
                } else {
                    x2 = x1 + 10;
                }
            }

            rects.add(new SelectionRect(x1, linePos.lineY(), x2 - x1, line.height));
        }

        return rects;
    }

    /**
     * Delete the currently selected text.
     * Caret moves to start of selection.
     *
     * @return true if selection was deleted, false if no selection
     */
    public boolean deleteSelection() {
        SelectionRange sel = getSelectionRange();
        if (sel == null || sel.isEmpty()) return false;

        // Delete characters from end to start to avoid index shifting issues
        // For simplicity, we'll delete char by char from end position backward
        // Position caret at end of selection, then repeatedly delete backward

        // Move caret to end of selection
        caretLine = sel.endLine();
        caretOffset = sel.endOffset();

        // Calculate total chars to delete
        int charsToDelete = countCharsInRange(sel);

        // Delete backward one char at a time
        for (int i = 0; i < charsToDelete; i++) {
            deleteCharBeforeCaretInternal();
        }

        // Clear selection
        clearSelection();

        return true;
    }

    /**
     * Count characters in a selection range.
     */
    private int countCharsInRange(SelectionRange sel) {
        int count = 0;
        for (int lineIdx = sel.startLine(); lineIdx <= sel.endLine(); lineIdx++) {
            if (lineIdx >= canonicalLines.size()) break;
            Line line = canonicalLines.get(lineIdx);

            int startOff = (lineIdx == sel.startLine()) ? sel.startOffset() : 0;
            int endOff = (lineIdx == sel.endLine()) ? sel.endOffset() : line.chars.size();

            count += Math.max(0, endOff - startOff);
        }
        return count;
    }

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

        // Compute absolute position by traversing block tree
        LinePosition linePos = computeLinePosition(lineIdx);
        if (linePos == null) return null;

        // X position: char X is relative to SPB, add SPB's absolute X
        int x;
        if (line.chars.isEmpty()) {
            x = linePos.blockX + 50;  // Default margin
        } else if (caretOffset <= 0) {
            x = linePos.blockX + line.chars.get(0).x;
        } else if (caretOffset >= line.chars.size()) {
            Char lastChar = line.chars.get(line.chars.size() - 1);
            x = linePos.blockX + lastChar.x + lastChar.width;
        } else {
            x = linePos.blockX + line.chars.get(caretOffset).x;
        }

        int y = linePos.lineY;
        int height = line.height;

        return new CaretPosition(x, y, height);
    }

    /**
     * Position info for a line: absolute coordinates.
     */
    private record LinePosition(int blockX, int blockY, int lineY) {}

    /**
     * Compute absolute position for a line in the canonical list.
     * Traverses block tree to find containing SPB and compute offsets.
     */
    private LinePosition computeLinePosition(int lineIndex) {
        return computeLinePositionInBlock(this, lineIndex, 0, 0);
    }

    private LinePosition computeLinePositionInBlock(Block block, int targetLineIndex, int baseX, int baseY) {
        int absX = baseX + block.x;
        int absY = baseY + block.y;

        if (block instanceof SoftParagraphBlock spb) {
            int start = spb.getCanonicalStartIndex();
            int end = spb.getCanonicalEndIndex();

            if (targetLineIndex >= start && targetLineIndex < end) {
                // Found the SPB - compute line Y within it
                int localLineIndex = targetLineIndex - start;
                int lineY = absY;

                // Sum heights of preceding lines within this SPB
                List<Line> localLines = spb.getLocalLines();
                for (int i = 0; i < localLineIndex && i < localLines.size(); i++) {
                    Line l = localLines.get(i);
                    lineY += l.height + l.spacingAfter;
                }

                return new LinePosition(absX, absY, lineY);
            }
        }

        // Recurse into children
        if (block instanceof StructuralBlock sb) {
            for (Block child : sb.getChildren()) {
                LinePosition result = computeLinePositionInBlock(child, targetLineIndex, absX, absY);
                if (result != null) return result;
            }
        }
        if (block instanceof TextBlock tb) {
            for (Block child : tb.getChildren()) {
                LinePosition result = computeLinePositionInBlock(child, targetLineIndex, absX, absY);
                if (result != null) return result;
            }
        }

        return null;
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
     *
     * @param lineIndex index in canonical list
     * @param targetX absolute X coordinate
     */
    private int findOffsetForX(int lineIndex, int targetX) {
        Line line = canonicalLines.get(lineIndex);
        if (line.chars.isEmpty()) return 0;

        // Get SPB's absolute X to convert targetX to relative
        LinePosition pos = computeLinePosition(lineIndex);
        int localX = (pos != null) ? targetX - pos.blockX : targetX;

        return findOffsetForXInLine(line, localX);
    }

    // === Hit Testing ===

    /**
     * Set caret position from document coordinates (scroll offset already applied).
     *
     * @param docX X coordinate in document space
     * @param docY Y coordinate in document space
     */
    public void setCaretFromDocumentPosition(int docX, int docY) {
        if (canonicalLines.isEmpty()) return;

        // Traverse block tree to find line at position
        HitTestResult result = hitTestBlock(this, docX, docY, 0, 0);
        if (result != null) {
            caretLine = result.lineIndex;
            caretOffset = result.charOffset;
        } else {
            // Click below content - go to end
            caretLine = canonicalLines.size() - 1;
            caretOffset = canonicalLines.get(caretLine).chars.size();
        }
    }

    private record HitTestResult(int lineIndex, int charOffset) {}

    /**
     * Hit test: find line and char offset at document coordinates.
     */
    private HitTestResult hitTestBlock(Block block, int docX, int docY, int baseX, int baseY) {
        int absX = baseX + block.x;
        int absY = baseY + block.y;

        // Check if point is within this block
        if (docY < absY || docY >= absY + block.height) {
            return null;
        }

        if (block instanceof SoftParagraphBlock spb) {
            // Find line within SPB by accumulating heights
            int lineY = absY;
            List<Line> localLines = spb.getLocalLines();

            for (int i = 0; i < localLines.size(); i++) {
                Line line = localLines.get(i);
                int lineBottom = lineY + line.height + line.spacingAfter;

                if (docY < lineBottom) {
                    // Found the line - find char offset
                    int localX = docX - absX;  // X relative to SPB
                    int charOffset = findOffsetForXInLine(line, localX);
                    int globalLineIndex = spb.getCanonicalStartIndex() + i;
                    return new HitTestResult(globalLineIndex, charOffset);
                }
                lineY = lineBottom;
            }

            // Below last line in SPB - use last line
            if (!localLines.isEmpty()) {
                int lastLocalIndex = localLines.size() - 1;
                Line lastLine = localLines.get(lastLocalIndex);
                int localX = docX - absX;
                int charOffset = findOffsetForXInLine(lastLine, localX);
                int globalLineIndex = spb.getCanonicalStartIndex() + lastLocalIndex;
                return new HitTestResult(globalLineIndex, charOffset);
            }
        }

        // Recurse into children
        if (block instanceof StructuralBlock sb) {
            for (Block child : sb.getChildren()) {
                HitTestResult result = hitTestBlock(child, docX, docY, absX, absY);
                if (result != null) return result;
            }
        }
        if (block instanceof TextBlock tb) {
            for (Block child : tb.getChildren()) {
                HitTestResult result = hitTestBlock(child, docX, docY, absX, absY);
                if (result != null) return result;
            }
        }

        return null;
    }

    /**
     * Find best char offset for X position within a line.
     * X is relative to the line's containing SPB.
     */
    private int findOffsetForXInLine(Line line, int localX) {
        if (line.chars.isEmpty()) return 0;

        int bestOffset = 0;
        int bestDistance = Math.abs(line.chars.get(0).x - localX);

        for (int i = 0; i < line.chars.size(); i++) {
            Char c = line.chars.get(i);
            int rightEdge = c.x + c.width;
            int distance = Math.abs(rightEdge - localX);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestOffset = i + 1;
            }
        }
        return bestOffset;
    }

    // ========================================================================
    // EDITING
    // ========================================================================

    /**
     * Insert a character at the current caret position.
     * If there's a selection, it is deleted first.
     *
     * @param ch the character to insert
     * @return true if insertion succeeded
     */
    public boolean insertCharAtCaret(char ch) {
        // Delete selection first if exists
        if (hasSelection()) {
            deleteSelection();
        }

        if (canonicalLines.isEmpty()) return false;

        // Clamp caretLine to valid range
        if (caretLine >= canonicalLines.size()) {
            caretLine = canonicalLines.size() - 1;
        }
        Line line = canonicalLines.get(caretLine);

        // Clamp caretOffset to valid range
        if (caretOffset > line.chars.size()) {
            caretOffset = line.chars.size();
        }

        // Find the TextBlock and position to insert into
        TextBlock targetBlock;
        int insertIndex;

        if (line.chars.isEmpty()) {
            // Empty line - need to find the SPB and its first text block
            // For now, just return false (can't insert into empty line without more context)
            return false;
        } else if (caretOffset == 0) {
            // Before first char - insert at start of first char's owner
            Char firstChar = line.chars.get(0);
            targetBlock = firstChar.owner;
            insertIndex = findCharIndexInTextBlock(targetBlock, firstChar);
        } else {
            // After some char - insert after that char in its owner
            Char charBefore = line.chars.get(caretOffset - 1);
            targetBlock = charBefore.owner;
            insertIndex = findCharIndexInTextBlock(targetBlock, charBefore) + 1;
        }

        if (targetBlock == null || insertIndex < 0) return false;

        // Capture state for undo
        String oldText = targetBlock.getText();
        if (oldText == null) oldText = "";
        int oldCaretLine = caretLine;
        int oldCaretOffset = caretOffset;
        int oldAnchorLine = anchorLine;
        int oldAnchorOffset = anchorOffset;

        // Modify the TextBlock's text
        String newText = oldText.substring(0, insertIndex) + ch + oldText.substring(insertIndex);
        targetBlock.setText(newText);

        // Re-layout the containing SPB (rebuilds canonical lines)
        relayoutContainingSPB(targetBlock);

        // Find new caret position: after the inserted character
        positionCaretAfterCharInBlock(targetBlock, insertIndex);

        // Create and push undo command (already executed)
        TextChangeCommand cmd = new TextChangeCommand(
                this, targetBlock, oldText, newText,
                oldCaretLine, oldCaretOffset,
                caretLine, caretOffset,
                oldAnchorLine, oldAnchorOffset
        );
        undoManager.pushExecuted(cmd);

        return true;
    }

    /**
     * Position caret after a specific character in a TextBlock.
     * Used after edits to find the new caret position in rebuilt canonical lines.
     *
     * @param block the TextBlock containing the character
     * @param charIndexInBlock index of the character within the block's text
     */
    private void positionCaretAfterCharInBlock(TextBlock block, int charIndexInBlock) {
        // Search canonical lines to find the character
        int charCount = 0;
        for (int lineIdx = 0; lineIdx < canonicalLines.size(); lineIdx++) {
            Line line = canonicalLines.get(lineIdx);
            for (int offset = 0; offset < line.chars.size(); offset++) {
                Char c = line.chars.get(offset);
                if (c.owner == block) {
                    if (charCount == charIndexInBlock) {
                        // Found the character - position caret after it
                        caretLine = lineIdx;
                        caretOffset = offset + 1;
                        return;
                    }
                    charCount++;
                }
            }
        }
        // Character not found - keep caret at end of document
        if (!canonicalLines.isEmpty()) {
            caretLine = canonicalLines.size() - 1;
            caretOffset = canonicalLines.get(caretLine).chars.size();
        }
    }

    /**
     * Position caret before a specific character in a TextBlock.
     * Used after deletes to find the new caret position in rebuilt canonical lines.
     *
     * @param block the TextBlock
     * @param charIndexInBlock index of the character to position before (may be past end)
     */
    private void positionCaretBeforeCharInBlock(TextBlock block, int charIndexInBlock) {
        // Search canonical lines to find the character at this index
        int charCount = 0;
        for (int lineIdx = 0; lineIdx < canonicalLines.size(); lineIdx++) {
            Line line = canonicalLines.get(lineIdx);
            for (int offset = 0; offset < line.chars.size(); offset++) {
                Char c = line.chars.get(offset);
                if (c.owner == block) {
                    if (charCount == charIndexInBlock) {
                        // Found the character - position caret before it
                        caretLine = lineIdx;
                        caretOffset = offset;
                        return;
                    }
                    charCount++;
                }
            }
        }
        // Index is past end of block's chars - find last char of this block
        // and position after it
        int lastLineIdx = -1;
        int lastOffset = -1;
        for (int lineIdx = 0; lineIdx < canonicalLines.size(); lineIdx++) {
            Line line = canonicalLines.get(lineIdx);
            for (int offset = 0; offset < line.chars.size(); offset++) {
                Char c = line.chars.get(offset);
                if (c.owner == block) {
                    lastLineIdx = lineIdx;
                    lastOffset = offset + 1;
                }
            }
        }
        if (lastLineIdx >= 0) {
            caretLine = lastLineIdx;
            caretOffset = lastOffset;
        } else if (!canonicalLines.isEmpty()) {
            // Block has no chars - stay at start
            caretLine = 0;
            caretOffset = 0;
        }
    }

    /**
     * Delete the character before the caret (Backspace).
     * If there's a selection, the selection is deleted instead.
     *
     * @return true if deletion succeeded
     */
    public boolean deleteCharBeforeCaret() {
        // If selection exists, delete it instead
        if (hasSelection()) {
            return deleteSelection();
        }

        return deleteCharBeforeCaretInternal();
    }

    /**
     * Internal: delete character before caret without checking selection.
     * Used by deleteSelection() to delete multiple chars.
     */
    private boolean deleteCharBeforeCaretInternal() {
        if (canonicalLines.isEmpty()) return false;

        // Nothing to delete if at start
        if (caretLine == 0 && caretOffset == 0) return false;

        // If at start of line, move to end of previous line first
        if (caretOffset == 0 && caretLine > 0) {
            caretLine--;
            Line prevLine = canonicalLines.get(caretLine);
            caretOffset = prevLine.chars.size();
            // TODO: Handle line joining (delete line break)
            return false;  // For now, don't handle cross-line deletion
        }

        Line line = canonicalLines.get(caretLine);
        if (line.chars.isEmpty() || caretOffset == 0) return false;

        // Get the char to delete (the one before caret)
        Char charToDelete = line.chars.get(caretOffset - 1);
        TextBlock targetBlock = charToDelete.owner;
        int deleteIndex = findCharIndexInTextBlock(targetBlock, charToDelete);

        if (targetBlock == null || deleteIndex < 0) return false;

        // Capture state for undo
        String oldText = targetBlock.getText();
        if (oldText == null || oldText.isEmpty()) return false;
        int oldCaretLine = caretLine;
        int oldCaretOffset = caretOffset;
        int oldAnchorLine = anchorLine;
        int oldAnchorOffset = anchorOffset;

        // Modify the TextBlock's text
        String newText = oldText.substring(0, deleteIndex) + oldText.substring(deleteIndex + 1);
        targetBlock.setText(newText);

        // Re-layout the containing SPB (rebuilds canonical lines)
        relayoutContainingSPB(targetBlock);

        // Position caret at where the deleted char was
        positionCaretBeforeCharInBlock(targetBlock, deleteIndex);

        // Create and push undo command
        TextChangeCommand cmd = new TextChangeCommand(
                this, targetBlock, oldText, newText,
                oldCaretLine, oldCaretOffset,
                caretLine, caretOffset,
                oldAnchorLine, oldAnchorOffset
        );
        undoManager.pushExecuted(cmd);

        return true;
    }

    /**
     * Delete the character after the caret (Delete key).
     * If there's a selection, the selection is deleted instead.
     *
     * @return true if deletion succeeded
     */
    public boolean deleteCharAfterCaret() {
        // If selection exists, delete it instead
        if (hasSelection()) {
            return deleteSelection();
        }

        if (canonicalLines.isEmpty()) return false;

        Line line = canonicalLines.get(caretLine);

        // Nothing to delete if at end
        if (caretOffset >= line.chars.size()) {
            // TODO: Handle line joining (delete line break at end)
            return false;
        }

        // Get the char to delete (the one at caret position)
        Char charToDelete = line.chars.get(caretOffset);
        TextBlock targetBlock = charToDelete.owner;
        int deleteIndex = findCharIndexInTextBlock(targetBlock, charToDelete);

        if (targetBlock == null || deleteIndex < 0) return false;

        // Capture state for undo
        String oldText = targetBlock.getText();
        if (oldText == null || oldText.isEmpty()) return false;
        int oldCaretLine = caretLine;
        int oldCaretOffset = caretOffset;
        int oldAnchorLine = anchorLine;
        int oldAnchorOffset = anchorOffset;

        // Modify the TextBlock's text
        String newText = oldText.substring(0, deleteIndex) + oldText.substring(deleteIndex + 1);
        targetBlock.setText(newText);

        // Re-layout the containing SPB (rebuilds canonical lines)
        relayoutContainingSPB(targetBlock);

        // Position caret at where deleted char was (same logical position)
        positionCaretBeforeCharInBlock(targetBlock, deleteIndex);

        // Create and push undo command
        TextChangeCommand cmd = new TextChangeCommand(
                this, targetBlock, oldText, newText,
                oldCaretLine, oldCaretOffset,
                caretLine, caretOffset,
                oldAnchorLine, oldAnchorOffset
        );
        undoManager.pushExecuted(cmd);

        return true;
    }

    /**
     * Find the index of a Char within its owning TextBlock's text.
     */
    private int findCharIndexInTextBlock(TextBlock block, Char targetChar) {
        String text = block.getText();
        if (text == null) return -1;

        // The chars in canonical list map to the text in order
        // Count how many chars from this block appear before targetChar
        int index = 0;
        for (Line line : canonicalLines) {
            for (Char c : line.chars) {
                if (c == targetChar) {
                    return index;
                }
                if (c.owner == block) {
                    index++;
                }
            }
        }
        return -1;
    }

    /**
     * Re-layout the SoftParagraphBlock containing a given TextBlock,
     * then notify parent to propagate height changes.
     */
    private void relayoutContainingSPB(TextBlock textBlock) {
        if (lastLayoutContext == null) return;

        // Walk up to find containing SPB
        SoftParagraphBlock spb = null;
        Block current = textBlock;
        while (current != null) {
            if (current instanceof SoftParagraphBlock s) {
                spb = s;
                break;
            }
            current = current.getParent();
        }
        if (spb == null) return;

        // Re-layout the SPB
        LayoutContext ctx = findLayoutContextForSPB(spb);
        if (ctx != null) {
            spb.layout(ctx);
        }

        // Notify parent to recalculate its height
        // This propagates up the tree, stopping when height doesn't change
        Block parent = spb.getParent();
        if (parent != null) {
            parent.onChildHeightChanged();
        }

        // Rebuild canonical list
        canonicalLines.clear();
        buildCanonicalLines(this);
    }

    /**
     * Find the LayoutContext for an SPB by walking up to find width constraints.
     * Uses the stored lastLayoutContext for measurer and wrapper.
     */
    private LayoutContext findLayoutContextForSPB(SoftParagraphBlock spb) {
        if (lastLayoutContext == null) return null;

        // Calculate available width by walking up parent chain
        int width = this.width;
        Block current = spb.getParent();
        while (current != null && current != this) {
            if (current instanceof StructuralBlock sb) {
                // Subtract border margins if shown
                if (sb.isShowBorders()) {
                    width -= sb.getBorderIndent() + sb.getBorderRightMargin();
                }
            }
            current = current.getParent();
        }
        // Subtract document margins
        if (isShowBorders()) {
            width -= getBorderIndent() + getBorderRightMargin();
        }

        // Create new context with computed width but same measurer/wrapper
        return lastLayoutContext.withWidth(width);
    }

    // ========================================================================
    // BOLD EDITING
    // ========================================================================

    /**
     * Info about a selection within a single TextBlock.
     * Contains the TextBlock and the character offsets within its text.
     */
    public record TextBlockSelectionInfo(TextBlock textBlock, int startOffset, int endOffset) {}

    /**
     * Toggle bold on the current selection.
     * Basic scenario: selection must be entirely within a single TextBlock
     * that is a direct child of a SoftParagraphBlock.
     *
     * @return true if bold was applied, false if prerequisites not met
     */
    public boolean toggleBoldOnSelection() {
        SelectionRange sel = getSelectionRange();
        if (sel == null || sel.isEmpty()) {
            return false;
        }

        // Find source TextBlock and validate prerequisite
        TextBlockSelectionInfo info = findTextBlockForSelection(sel);
        if (info == null) {
            log.warn("Bold: selection spans multiple TextBlocks - not supported yet");
            return false;
        }

        // Find parent SoftParagraphBlock
        SoftParagraphBlock spb = findContainingSPB(info.textBlock);
        if (spb == null) {
            log.warn("Bold: could not find parent SoftParagraphBlock");
            return false;
        }

        // Verify source is direct child of SPB
        if (!spb.getChildren().contains(info.textBlock)) {
            log.warn("Bold: source TextBlock is not a direct child of SoftParagraphBlock - not supported yet");
            return false;
        }

        // Delegate to SPB — it handles everything including caret/selection
        spb.applyBold(info.textBlock, info.startOffset, info.endOffset);
        return true;
    }

    /**
     * Find the single TextBlock containing the entire selection,
     * and calculate character offsets within that block's text.
     *
     * @return info with TextBlock and offsets, or null if selection spans multiple blocks
     */
    private TextBlockSelectionInfo findTextBlockForSelection(SelectionRange sel) {
        TextBlock owner = null;
        int firstCharIndexInOwner = -1;
        int lastCharIndexInOwner = -1;
        int charCountInOwner = 0;

        for (int lineIdx = sel.startLine(); lineIdx <= sel.endLine(); lineIdx++) {
            if (lineIdx >= canonicalLines.size()) break;
            Line line = canonicalLines.get(lineIdx);

            int startOff = (lineIdx == sel.startLine()) ? sel.startOffset() : 0;
            int endOff = (lineIdx == sel.endLine()) ? sel.endOffset() : line.chars.size();

            for (int i = startOff; i < endOff && i < line.chars.size(); i++) {
                Char c = line.chars.get(i);

                if (owner == null) {
                    owner = c.owner;
                    firstCharIndexInOwner = findCharIndexInOwner(c, owner);
                    charCountInOwner = 1;
                } else if (c.owner != owner) {
                    // Selection spans multiple TextBlocks
                    return null;
                } else {
                    charCountInOwner++;
                }
                lastCharIndexInOwner = findCharIndexInOwner(c, owner);
            }
        }

        if (owner == null || firstCharIndexInOwner < 0) {
            return null;
        }

        return new TextBlockSelectionInfo(owner, firstCharIndexInOwner, lastCharIndexInOwner + 1);
    }

    /**
     * Find the index of a Char within its owner TextBlock's text.
     */
    private int findCharIndexInOwner(Char targetChar, TextBlock owner) {
        int index = 0;
        for (Line line : canonicalLines) {
            for (Char c : line.chars) {
                if (c == targetChar) {
                    return index;
                }
                if (c.owner == owner) {
                    index++;
                }
            }
        }
        return -1;
    }

    /**
     * Find the SoftParagraphBlock containing a given TextBlock.
     */
    private SoftParagraphBlock findContainingSPB(TextBlock textBlock) {
        Block current = textBlock.getParent();
        while (current != null) {
            if (current instanceof SoftParagraphBlock spb) {
                return spb;
            }
            current = current.getParent();
        }
        return null;
    }
}
