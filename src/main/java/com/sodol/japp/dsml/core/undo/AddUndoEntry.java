package com.sodol.japp.dsml.core.undo;

/**
 * Undo entry for block additions.
 * Only stores path — no HTML needed since block exists in document.
 * Undo operation: remove block at path.
 */
public class AddUndoEntry extends UndoEntry {

    public AddUndoEntry(BlockPath blockPath, CaretPosition caretPosition, SelectionState selectionState) {
        super(blockPath, null, caretPosition, selectionState);  // No HTML needed
    }

    @Override
    public String getDescription() {
        return "Add at " + affectedBlockPath;
    }
}
