package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.*;

public class EA_CR extends EditAction {
    public EA_CR(DsmlGenericDocument document) {
        super(document);
    }

    @Override
    public void apply(EditContext editContext) {
        SoftPar softPar = document.getFocusedSoftPar();

        if (softPar == null) {
            return;
        }

        AncestorChain ancestorChain = document.getFocusedSoftPar().getAncestorChain();

        // add hard par
        if (ancestorChain.getSize() > 2) {

            AncestorChainItem softParItem = ancestorChain.getLast();
            if (softParItem.getPrev().block instanceof HardPar hardPar) {

                editContext.addDefaultUndoAction();
                document.setRecalcNeeded(true);

                StructuralBlock sb = (StructuralBlock) hardPar.getParent();

                int index = hardPar.getIndexInParentsChildren();

                HardPar newHardPar = new HardPar(sb, null);
                sb.insertChildAt(index + 1, newHardPar, true);
                SoftPar newSoftPar = new SoftPar(newHardPar, null);
                newHardPar.add(newSoftPar);
                document.setFocusedSoftPar(newSoftPar);
                newSoftPar.onFocusReceived();
                return;
            }
        } // possibly add hard par

    }
}
