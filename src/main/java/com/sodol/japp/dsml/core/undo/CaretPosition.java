package com.sodol.japp.dsml.core.undo;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.core.TextRun;

/**
 * Serializable caret position using paths, not object references.
 * Survives tree replacement during undo.
 */
public class CaretPosition {

    private final BlockPath softParPath;
    private final int charOffset;

    // If caret is inside the affected subtree, stores relative path from affected block
    // so we can find equivalent position in restored subtree
    private final int[] relativePathFromAffected;

    public CaretPosition(BlockPath softParPath, int charOffset, int[] relativePathFromAffected) {
        this.softParPath = softParPath;
        this.charOffset = charOffset;
        this.relativePathFromAffected = relativePathFromAffected;
    }

    /**
     * Captures current caret position from the document.
     *
     * @param doc           the document
     * @param affectedBlock the block being snapshotted (to compute relative path if caret is inside)
     * @return CaretPosition, or null if no caret
     */
    public static CaretPosition capture(DsmlGenericDocument doc, TextBlock affectedBlock) {
        SoftPar focusedSoftPar = doc.getFocusedSoftPar();
        if (focusedSoftPar == null || focusedSoftPar.getCaretBox() == null) {
            return null;
        }

        BlockPath absolutePath = BlockPath.of(focusedSoftPar);
        int charOffset = focusedSoftPar.getCaretBox().getIndexInSoftPar();

        int[] relativePath = null;
        if (affectedBlock.isAncestorOf(focusedSoftPar)) {
            relativePath = BlockPath.computeRelativePath(affectedBlock, focusedSoftPar);
        }

        return new CaretPosition(absolutePath, charOffset, relativePath);
    }

    /**
     * Restores caret position after undo.
     *
     * @param doc           the document
     * @param restoredBlock the block that was restored (for relative path resolution)
     */
    public void restore(DsmlGenericDocument doc, TextBlock restoredBlock) {
        SoftPar sp;

        if (relativePathFromAffected != null && restoredBlock != null) {
            // Caret was inside restored subtree — use relative path
            TextBlock target = BlockPath.walkRelativePath(restoredBlock, relativePathFromAffected);
            sp = (target instanceof SoftPar) ? (SoftPar) target : null;
        } else {
            // Caret was outside — absolute path still valid
            TextBlock target = softParPath.resolve(doc);
            sp = (target instanceof SoftPar) ? (SoftPar) target : null;
        }

        if (sp == null) {
            return;
        }

        doc.setFocusedSoftPar(sp);
        TextRun.CharBox box = sp.getCharBoxAt(charOffset);
        if (box != null) {
            sp.setCaretBox(box);
        }
    }

    public BlockPath getSoftParPath() {
        return softParPath;
    }

    public int getCharOffset() {
        return charOffset;
    }

    public int[] getRelativePathFromAffected() {
        return relativePathFromAffected;
    }

    public boolean isInsideAffectedSubtree() {
        return relativePathFromAffected != null;
    }
}
