package com.sodol.japp.dsml.core.undo;

import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.dsml_parser.DSML_Parser_StructuralBlock;
import com.sodol.japp.dsml.dsml_parser.DsmlParsingContext;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Manages undo operations for a Document.
 * Phase 1: basic stack, no redo, no coalescing.
 */
public class UndoStack {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Deque<UndoEntry> stack = new ArrayDeque<>();
    private final DsmlGenericDocument document;

    // Dirty tracking: saved state is reachable only if we haven't undone past it
    private int savedAtSize = 0;
    private boolean wentBelowSaved = false;

    // Suppresses undo entry creation during undo operations
    private boolean undoing = false;

    public UndoStack(DsmlGenericDocument document) {
        this.document = document;
    }

    /**
     * Pushes an entry onto the undo stack.
     * Ignored if currently undoing (to prevent recursive entries).
     */
    public void push(UndoEntry entry) {
/*
        if (undoing) {
            log.trace("Ignoring push during undo: {}", entry.getDescription());
            return;
        }
        stack.push(entry);
        log.trace("Pushed undo entry: {} (stack size: {})", entry.getDescription(), stack.size());
*/
    }

    /**
     * Returns true if an undo operation is in progress.
     * Used to suppress undo entry creation during undo.
     */
    public boolean isUndoing() {
        return undoing;
    }

    /**
     * Returns true if there are entries to undo.
     */
    public boolean canUndo() {
        return !stack.isEmpty();
    }

    /**
     * Performs undo based on entry type:
     * - AddUndoEntry: remove the added block
     * - RemoveUndoEntry: re-add the removed block from HTML
     * - ContentUndoEntry: replace block content from HTML
     */
    public void undo() {
        if (stack.isEmpty()) {
            log.trace("Nothing to undo");
            return;
        }

        UndoEntry entry = stack.pop();
        log.trace("Undoing: {} (remaining: {})", entry.getDescription(), stack.size());

        undoing = true;  // Suppress undo entry creation
        try {
            TextBlock restoredBlock = null;

            if (entry instanceof AddUndoEntry) {
                // Undo ADD = remove the block
                restoredBlock = undoAdd(entry);

            } else if (entry instanceof RemoveUndoEntry) {
                // Undo REMOVE = re-add the block from HTML
                restoredBlock = undoRemove(entry);

            } else if (entry instanceof ContentUndoEntry) {
                // Undo MODIFY = replace block content from HTML
                restoredBlock = undoContent(entry);
            }

            // Restore caret position
            if (entry.getCaretPosition() != null) {
                entry.getCaretPosition().restore(document, restoredBlock);
            }

            // Restore selection
            if (entry.getSelectionState() != null && restoredBlock != null) {
                entry.getSelectionState().restore(document, restoredBlock);
            }

            // Check if we went below saved point
            if (stack.size() < savedAtSize) {
                wentBelowSaved = true;
            }

            // Mark content changed so editor recalcs and fires callback
            document.markContentChanged(null);

            log.trace("Undo complete");

        } catch (Exception e) {
            log.error("Undo failed", e);
        } finally {
            undoing = false;
        }
    }

    /**
     * Undo an ADD operation: remove the block at path.
     */
    private TextBlock undoAdd(UndoEntry entry) {
        StructuralBlock parent = entry.getAffectedBlockPath().resolveParent(document);
        int childIndex = entry.getAffectedBlockPath().lastIndex();

        if (parent == null || childIndex < 0 || childIndex >= parent.getChildren().size()) {
            log.error("Cannot resolve block for undo add: {}", entry.getAffectedBlockPath());
            return null;
        }

        // Remove without creating undo entry
        BlockWithOwnHeight child = parent.getChildren().get(childIndex);
        parent.removeChildInternal(child, true, false);
        return null;  // No block to restore caret to
    }

    /**
     * Undo a REMOVE operation: re-add the block from HTML at path.
     */
    private TextBlock undoRemove(UndoEntry entry) {
        StructuralBlock parent = entry.getAffectedBlockPath().resolveParent(document);
        int childIndex = entry.getAffectedBlockPath().lastIndex();

        if (parent == null) {
            log.error("Cannot resolve parent for undo remove: {}", entry.getAffectedBlockPath());
            return null;
        }

        // Parse HTML to create block (auto-adds to parent at end)
        TextBlock newBlock = parseHtmlToBlock(entry.getHtmlSnapshot(), parent);
        if (newBlock == null) {
            log.error("Failed to parse HTML for undo remove");
            return null;
        }

        // Move from end to correct position
        List<BlockWithOwnHeight> children = parent.getChildren();
        int lastIdx = children.size() - 1;
        BlockWithOwnHeight block = children.remove(lastIdx);

        // Validate and clamp childIndex to valid range
        if (childIndex < 0) {
            childIndex = 0;
        } else if (childIndex > children.size()) {
            log.warn("childIndex {} exceeds children size {}, inserting at end", childIndex, children.size());
            childIndex = children.size();
        }

        // Insert at original position (or clamped position)
        children.add(childIndex, block);
        // Reindex
        for (int i = childIndex; i < children.size(); i++) {
            children.get(i).setIndexInParentsChildren(i);
        }

        return newBlock;
    }

    /**
     * Undo a MODIFY operation: replace block content from HTML.
     */
    private TextBlock undoContent(UndoEntry entry) {
        StructuralBlock parent = entry.getAffectedBlockPath().resolveParent(document);
        int childIndex = entry.getAffectedBlockPath().lastIndex();

        if (parent == null) {
            log.error("Cannot resolve parent for undo content: {}", entry.getAffectedBlockPath());
            return null;
        }

        List<BlockWithOwnHeight> children = parent.getChildren();
        if (childIndex < 0 || childIndex >= children.size()) {
            log.error("Child index out of bounds: {} (size: {})", childIndex, children.size());
            return null;
        }

        // Parse HTML to create new block (auto-adds to parent at end)
        TextBlock newBlock = parseHtmlToBlock(entry.getHtmlSnapshot(), parent);
        if (newBlock == null) {
            log.error("Failed to parse HTML for undo content");
            return null;
        }

        // Remove new block from end (where it was auto-added)
        int lastIdx = children.size() - 1;
        children.remove(lastIdx);

        // Replace old block at target index
        BlockWithOwnHeight newBlockWithHeight = (BlockWithOwnHeight) newBlock;
        children.set(childIndex, newBlockWithHeight);
        newBlockWithHeight.setIndexInParentsChildren(childIndex);

        return newBlock;
    }

    /**
     * Parses HTML snapshot to create a block. The block is auto-added to parent.
     */
    private TextBlock parseHtmlToBlock(String htmlSnapshot, StructuralBlock parent) {
        // Wrap in body to parse
        String html = "<body>" + htmlSnapshot + "</body>";
        org.jsoup.nodes.Document jsoupDoc = Jsoup.parse(html);
        Element body = jsoupDoc.body();

        if (body.childrenSize() == 0) {
            log.error("No children in parsed HTML");
            return null;
        }

        Element childElement = body.child(0);

        // Create parser and parse the single child
        DsmlParsingContext ctx = new DsmlParsingContext(document);
        DSML_Parser_StructuralBlock parser = new DSML_Parser_StructuralBlock(null, parent, body, ctx);
        return parser.parseChild(childElement);
    }

    /**
     * Returns the current stack size (for debugging).
     */
    public int size() {
        return stack.size();
    }

    /**
     * Clears all undo entries and resets dirty tracking.
     */
    public void clear() {
        stack.clear();
        savedAtSize = 0;
        wentBelowSaved = false;
        log.trace("Undo stack cleared");
    }

    /**
     * Marks the current state as saved. Call this after document save.
     */
    public void markSaved() {
        savedAtSize = stack.size();
        wentBelowSaved = false;
        log.trace("Marked saved at stack size: {}", savedAtSize);
    }

    /**
     * Returns true if the document has unsaved changes.
     * Dirty if: stack size differs from saved size, or we undid past the saved point.
     */
    public boolean isDirty() {
        return stack.size() != savedAtSize || wentBelowSaved;
    }
}
