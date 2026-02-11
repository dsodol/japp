package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.AncestorChainItem;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

public class ChapterOwnContent extends StructuralBlock {
    public ChapterOwnContent(StructuralBlock parent, String id) {
        super(parent, id);
    }

    protected void newPar() {

    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {

        if (ancestorChainItem.beforeLast(2) && ancestorChainItem.getNextBlock() instanceof DsmlHardPar hardPar && ancestorChainItem.getNext().getNextBlock() instanceof SoftPar softPar) {
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 0) {
                DsmlHardPar newHardPar = new DsmlHardPar(this, null);
                add(newHardPar);
                newHardPar.onFocusReceived();
                return;
            }

        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

}
