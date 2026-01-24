package com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.StructuralBlock;

/**
 * Command for removing a block from a structural parent.
 *
 * <p>Execute removes the block at the specified index.
 * Undo re-inserts it at the same position.
 */
public class BlockRemoveCommand implements EditCommand {

    private final DocumentBlock document;
    private final StructuralBlock parent;
    private final Block removedBlock;
    private final int index;

    // Caret state after removal
    private final int caretLine;
    private final int caretOffset;

    /**
     * Create a block remove command.
     *
     * @param document     the document (for relayout)
     * @param parent       the parent block to remove from
     * @param removedBlock the block being removed (saved for undo)
     * @param index        position in parent's children list
     * @param caretLine    caret line after removal
     * @param caretOffset  caret offset after removal
     */
    public BlockRemoveCommand(
            DocumentBlock document,
            StructuralBlock parent,
            Block removedBlock,
            int index,
            int caretLine,
            int caretOffset) {
        this.document = document;
        this.parent = parent;
        this.removedBlock = removedBlock;
        this.index = index;
        this.caretLine = caretLine;
        this.caretOffset = caretOffset;
    }

    @Override
    public void execute() {
        parent.removeChildAt(index);
        document.fullRelayout();
        document.setCaretPosition(caretLine, caretOffset);
        document.clearSelection();
    }

    @Override
    public void undo() {
        parent.addChildAt(index, removedBlock);
        document.fullRelayout();
        // Caret position after undo would need to be tracked separately
        document.clearSelection();
    }

    @Override
    public String getDescription() {
        return "Remove block";
    }
}
