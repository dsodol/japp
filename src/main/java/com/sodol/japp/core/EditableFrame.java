package com.sodol.japp.core;

/**
 * Interface for frames that have editable content with dirty state.
 *
 * ContentFrame.prepareForExit() checks for this interface and provides
 * generic Save/Discard/Cancel dialog handling.
 *
 * Implementers must:
 * - Track dirty state and return it from isDirty()
 * - Implement revertToSaved() to restore content to last saved state
 * - Implement save() with callback for async save operations
 */
public interface EditableFrame {

    /**
     * Check if this frame has unsaved changes.
     */
    boolean isDirty();

    /**
     * Revert content to last saved state.
     * Called when user chooses "Discard" during app exit.
     * Must clear dirty state after reverting.
     */
    void revertToSaved();

    /**
     * Save the content.
     * Must call onComplete when save is finished (success or failure).
     *
     * @param onComplete callback to invoke after save completes
     */
    void save(Runnable onComplete);
}
