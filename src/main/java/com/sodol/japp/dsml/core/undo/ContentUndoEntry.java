package com.sodol.japp.dsml.core.undo;

/**
 * Generic content change entry.
 * Phase 1 implementation — future subclasses: TypingUndoEntry, PasteUndoEntry, etc.
 */
public class ContentUndoEntry extends UndoEntry {

    public ContentUndoEntry(BlockPath affectedBlockPath, String htmlSnapshot,
                            CaretPosition caretPosition, SelectionState selectionState) {
        super(affectedBlockPath, htmlSnapshot, caretPosition, selectionState);
    }

    @Override
    public String getDescription() {
        return "Content change at " + affectedBlockPath;
    }
}
