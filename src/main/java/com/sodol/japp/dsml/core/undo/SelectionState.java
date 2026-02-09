package com.sodol.japp.dsml.core.undo;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.core.TextRun;

/**
 * Serializable selection state using paths, not object references.
 * Selection is defined by anchor (where selection started) and extent (current caret).
 */
public class SelectionState {

    private final CaretPosition anchor;
    private final CaretPosition extent;

    public SelectionState(CaretPosition anchor, CaretPosition extent) {
        this.anchor = anchor;
        this.extent = extent;
    }

    /**
     * Captures current selection from the document.
     *
     * @param doc           the document
     * @param affectedBlock the block being snapshotted
     * @return SelectionState, or null if no selection
     */
    public static SelectionState capture(DsmlGenericDocument doc, TextBlock affectedBlock) {
        TextRun.CharBox selectionAnchor = doc.getSelectionAnchor();
        SoftPar focusedSoftPar = doc.getFocusedSoftPar();

        if (selectionAnchor == null || focusedSoftPar == null) {
            return null;
        }

        // Capture anchor position
        SoftPar anchorSoftPar = selectionAnchor.getSoftPar();
        BlockPath anchorPath = BlockPath.of(anchorSoftPar);
        int anchorOffset = selectionAnchor.getIndexInSoftPar();
        int[] anchorRelative = null;
        if (affectedBlock.isAncestorOf(anchorSoftPar)) {
            anchorRelative = BlockPath.computeRelativePath(affectedBlock, anchorSoftPar);
        }
        CaretPosition anchorPos = new CaretPosition(anchorPath, anchorOffset, anchorRelative);

        // Capture extent (caret) position
        CaretPosition extentPos = CaretPosition.capture(doc, affectedBlock);
        if (extentPos == null) {
            return null;
        }

        return new SelectionState(anchorPos, extentPos);
    }

    /**
     * Restores selection after undo.
     *
     * @param doc           the document
     * @param restoredBlock the block that was restored
     */
    public void restore(DsmlGenericDocument doc, TextBlock restoredBlock) {
        // First restore caret position (extent)
        extent.restore(doc, restoredBlock);

        // Then restore anchor
        SoftPar anchorSoftPar;
        if (anchor.isInsideAffectedSubtree() && restoredBlock != null) {
            TextBlock target = BlockPath.walkRelativePath(restoredBlock, anchor.getRelativePathFromAffected());
            anchorSoftPar = (target instanceof SoftPar) ? (SoftPar) target : null;
        } else {
            TextBlock target = anchor.getSoftParPath().resolve(doc);
            anchorSoftPar = (target instanceof SoftPar) ? (SoftPar) target : null;
        }

        if (anchorSoftPar != null) {
            TextRun.CharBox anchorBox = anchorSoftPar.getCharBoxAt(anchor.getCharOffset());
            if (anchorBox != null) {
                doc.setSelectionAnchor(anchorBox);
                doc.updateSelection();
            }
        }
    }

    public CaretPosition getAnchor() {
        return anchor;
    }

    public CaretPosition getExtent() {
        return extent;
    }
}
