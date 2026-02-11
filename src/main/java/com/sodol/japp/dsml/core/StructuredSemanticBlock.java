package com.sodol.japp.dsml.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

/**
 * A semantic block that can contain paragraphs and other structured content.
 * <p>
 * Examples:
 * - Document (contains HardPar, ListBlock, CodeBlock, Blockquote, etc.)
 * - Blockquote (contains HardPar)
 * - Future: Chapter's anonymous subchapter content
 * <p>
 * Key distinction from ContinuousSemanticBlock: CAN contain HardPar.
 */
public class StructuredSemanticBlock extends SemanticBlock {

    public StructuredSemanticBlock(StructuralBlock parent, String id) {
        super(parent, id);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return true;
    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {

/*
        if (ancestorChainItem.beforeLast(2) && ancestorChainItem.getNextBlock() instanceof HardPar hardPar && ancestorChainItem.getNext().getNextBlock() instanceof SoftPar softPar) {
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 0) {
                HardPar newHardPar = new HardPar(this, null);
                add(newHardPar);
                SoftPar newSoftPar = new SoftPar(newHardPar, null);
                newHardPar.add(newSoftPar);
                document.focusedSoftPar = newSoftPar;
                newSoftPar.onFocusReceived();
                return;
            }

        }
*/

        super.handleKeyEvent(ancestorChainItem, event);
    }
}
