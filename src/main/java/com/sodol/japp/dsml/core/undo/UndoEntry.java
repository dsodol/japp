package com.sodol.japp.dsml.core.undo;

/**
 * Abstract base class for undo entries.
 * Subclasses represent different types of content changes (typing, paste, style, structural).
 */
public abstract class UndoEntry {

    protected final BlockPath affectedBlockPath;
    protected final String htmlSnapshot;
    protected final CaretPosition caretPosition;
    protected final SelectionState selectionState;

    protected UndoEntry(BlockPath affectedBlockPath, String htmlSnapshot,
                        CaretPosition caretPosition, SelectionState selectionState) {
        this.affectedBlockPath = affectedBlockPath;
        this.htmlSnapshot = htmlSnapshot;
        this.caretPosition = caretPosition;
        this.selectionState = selectionState;
    }

    public BlockPath getAffectedBlockPath() {
        return affectedBlockPath;
    }

    public String getHtmlSnapshot() {
        return htmlSnapshot;
    }

    public CaretPosition getCaretPosition() {
        return caretPosition;
    }

    public SelectionState getSelectionState() {
        return selectionState;
    }

    /**
     * Returns a description of this entry for debugging/logging.
     */
    public abstract String getDescription();
}
