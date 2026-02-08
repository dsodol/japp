package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.AncestorChainItem;
import com.sodol.japp.dsml.HardPar;
import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.StructuralBlock;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

public class ChapterOwnContent extends StructuralBlock {
    public ChapterOwnContent(StructuralBlock parent) {
        super(parent);
        new DsmlHardPar(this);
    }

    public ChapterOwnContent(StructuralBlock parent, String id) {
        super(parent, id);
        // Children come from parsing
    }

    protected void newPar() {

    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {

        if (ancestorChainItem.beforeLast(2) && ancestorChainItem.getNextBlock() instanceof DsmlHardPar hardPar && ancestorChainItem.getNext().getNextBlock() instanceof SoftPar softPar) {
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 0) {

                DsmlHardPar newHardPar = new DsmlHardPar(this);
                //SoftPar newSoftPar = new SoftPar(newHardPar);
                newHardPar.onFocusReceived();
                document.markContentChanged();
                return;
            }

        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

}
