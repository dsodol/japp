package com.sodol.japp.subapps.poc.dshtml_editor.blocks.undo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Manages undo/redo stacks for editing operations.
 *
 * <p>Commands are pushed after execution. Undo pops from undo stack
 * and pushes to redo stack. New edits clear the redo stack.
 */
public class UndoManager {

    private final Deque<EditCommand> undoStack = new ArrayDeque<>();
    private final Deque<EditCommand> redoStack = new ArrayDeque<>();

    /** Maximum number of undo levels */
    private static final int MAX_UNDO = 100;

    /**
     * Execute a command and add it to the undo stack.
     * Clears the redo stack (new edit invalidates redo history).
     */
    public void execute(EditCommand cmd) {
        cmd.execute();
        undoStack.push(cmd);
        redoStack.clear();

        // Limit undo stack size
        if (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
    }

    /**
     * Push a command to the undo stack WITHOUT executing it.
     * Use when the command was already executed by other code.
     * Clears the redo stack.
     */
    public void pushExecuted(EditCommand cmd) {
        undoStack.push(cmd);
        redoStack.clear();

        if (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
    }

    /**
     * Undo the most recent command.
     *
     * @return true if undo was performed
     */
    public boolean undo() {
        if (undoStack.isEmpty()) return false;

        EditCommand cmd = undoStack.pop();
        cmd.undo();
        redoStack.push(cmd);
        return true;
    }

    /**
     * Redo the most recently undone command.
     *
     * @return true if redo was performed
     */
    public boolean redo() {
        if (redoStack.isEmpty()) return false;

        EditCommand cmd = redoStack.pop();
        cmd.execute();
        undoStack.push(cmd);
        return true;
    }

    /**
     * Check if undo is available.
     */
    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    /**
     * Check if redo is available.
     */
    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    /**
     * Clear all undo/redo history.
     */
    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }

    /**
     * Get the number of available undo steps.
     */
    public int getUndoCount() {
        return undoStack.size();
    }

    /**
     * Get the number of available redo steps.
     */
    public int getRedoCount() {
        return redoStack.size();
    }
}
