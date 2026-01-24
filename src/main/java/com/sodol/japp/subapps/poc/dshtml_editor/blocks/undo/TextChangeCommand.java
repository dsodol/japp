package com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.TextBlock;

/**
 * Command for text changes within a TextBlock.
 *
 * <p>Captures the text before and after the change, plus caret and selection state.
 * On undo, restores old text and caret/selection. On execute/redo, applies new text.
 */
public class TextChangeCommand implements EditCommand {

    private final DocumentBlock document;
    private final TextBlock block;
    private final String oldText;
    private final String newText;

    // Caret state before change
    private final int oldCaretLine;
    private final int oldCaretOffset;

    // Caret state after change
    private final int newCaretLine;
    private final int newCaretOffset;

    // Selection anchor before change (-1 if no selection)
    private final int oldAnchorLine;
    private final int oldAnchorOffset;

    /**
     * Create a text change command.
     *
     * @param document       the document (for relayout and caret)
     * @param block          the TextBlock being modified
     * @param oldText        text before the change
     * @param newText        text after the change
     * @param oldCaretLine   caret line before change
     * @param oldCaretOffset caret offset before change
     * @param newCaretLine   caret line after change
     * @param newCaretOffset caret offset after change
     * @param oldAnchorLine  selection anchor line before change (-1 if none)
     * @param oldAnchorOffset selection anchor offset before change
     */
    public TextChangeCommand(
            DocumentBlock document,
            TextBlock block,
            String oldText,
            String newText,
            int oldCaretLine,
            int oldCaretOffset,
            int newCaretLine,
            int newCaretOffset,
            int oldAnchorLine,
            int oldAnchorOffset) {
        this.document = document;
        this.block = block;
        this.oldText = oldText;
        this.newText = newText;
        this.oldCaretLine = oldCaretLine;
        this.oldCaretOffset = oldCaretOffset;
        this.newCaretLine = newCaretLine;
        this.newCaretOffset = newCaretOffset;
        this.oldAnchorLine = oldAnchorLine;
        this.oldAnchorOffset = oldAnchorOffset;
    }

    @Override
    public void execute() {
        block.setText(newText);
        document.relayoutAndRebuild(block);
        document.setCaretPosition(newCaretLine, newCaretOffset);
        document.clearSelection();
    }

    @Override
    public void undo() {
        block.setText(oldText);
        document.relayoutAndRebuild(block);
        document.setCaretPosition(oldCaretLine, oldCaretOffset);

        // Restore selection if there was one
        if (oldAnchorLine >= 0) {
            document.setSelectionAnchor(oldAnchorLine, oldAnchorOffset);
        } else {
            document.clearSelection();
        }
    }

    @Override
    public String getDescription() {
        if (newText.length() > oldText.length()) {
            return "Insert text";
        } else if (newText.length() < oldText.length()) {
            return "Delete text";
        } else {
            return "Change text";
        }
    }

    /**
     * Get the TextBlock this command modifies.
     */
    public TextBlock getBlock() {
        return block;
    }
}
