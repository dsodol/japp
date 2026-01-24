package com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.StructuralBlock;

/**
 * Command for adding a block to a structural parent.
 *
 * <p>Execute adds the block at the specified index.
 * Undo removes it.
 */
public class BlockAddCommand implements EditCommand {

    private final DocumentBlock document;
    private final StructuralBlock parent;
    private final Block addedBlock;
    private final int index;

    // Caret state after adding
    private final int caretLine;
    private final int caretOffset;

    /**
     * Create a block add command.
     *
     * @param document    the document (for relayout)
     * @param parent      the parent block to add to
     * @param addedBlock  the block to add
     * @param index       position in parent's children list
     * @param caretLine   caret line after adding
     * @param caretOffset caret offset after adding
     */
    public BlockAddCommand(
            DocumentBlock document,
            StructuralBlock parent,
            Block addedBlock,
            int index,
            int caretLine,
            int caretOffset) {
        this.document = document;
        this.parent = parent;
        this.addedBlock = addedBlock;
        this.index = index;
        this.caretLine = caretLine;
        this.caretOffset = caretOffset;
    }

    @Override
    public void execute() {
        parent.addChildAt(index, addedBlock);
        document.fullRelayout();
        document.setCaretPosition(caretLine, caretOffset);
        document.clearSelection();
    }

    @Override
    public void undo() {
        parent.removeChildAt(index);
        document.fullRelayout();
        // Caret position after undo would need to be tracked separately
        // For now, just clear selection
        document.clearSelection();
    }

    @Override
    public String getDescription() {
        return "Add block";
    }
}
