package com.sodol.japp.dsml.core.undo;

/**
 * Undo entry for block removals.
 * Stores path + HTML — block is gone, need HTML to recreate.
 * Undo operation: parse HTML, insert at path.
 */
public class RemoveUndoEntry extends UndoEntry {

    public RemoveUndoEntry(BlockPath blockPath, String htmlSnapshot,
                           CaretPosition caretPosition, SelectionState selectionState) {
        super(blockPath, htmlSnapshot, caretPosition, selectionState);
    }

    @Override
    public String getDescription() {
        return "Remove at " + affectedBlockPath;
    }
}
