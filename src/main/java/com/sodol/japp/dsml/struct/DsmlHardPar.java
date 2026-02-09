package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.AncestorChainItem;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

public class DsmlHardPar extends StructuralBlock {
    public DsmlHardPar(StructuralBlock parent) {
        super(parent);
        new SoftPar(this);
    }

    public DsmlHardPar(StructuralBlock parent, String id) {
        super(parent, id);
        // Children come from parsing
    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {
        if (ancestorChainItem.getNextBlock() instanceof SoftPar softPar && ancestorChainItem.beforeLast()) {
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) != 0) {
                SoftPar newSoftPar = new SoftPar(this);  // Auto-add handles undo snapshot
                document.setFocusedSoftPar(newSoftPar);
                newSoftPar.onFocusReceived();
                return;
            }
        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

}
