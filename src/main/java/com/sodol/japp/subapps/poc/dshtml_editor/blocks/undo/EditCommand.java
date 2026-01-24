package com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo;

/**
 * Command interface for undoable editing operations.
 *
 * <p>Each command knows how to execute (do/redo) and undo itself.
 * Commands are atomic — composite operations push multiple commands to the stack.
 */
public interface EditCommand {

    /**
     * Execute the operation (also used for redo).
     */
    void execute();

    /**
     * Reverse the operation.
     */
    void undo();

    /**
     * Get a description for debugging/UI.
     */
    String getDescription();
}
