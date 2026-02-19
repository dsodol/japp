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

                // the caret is at the very end of the hard par, just create a new empty hardpar
                if (softPar.getIndexInParentsChildren() == hardPar.getChildren().size() - 1 && softPar.getCaretBox() == softPar.getLastCharBox()) {
                    return;
                }

                if (softPar.getCaretBox() != softPar.getLastCharBox()) {
                    softPar.split(softPar.getCaretBox(), newSoftPar);
                    newSoftPar.onFocusReceived();
                }

                if (softPar.getIndexInParentsChildren() == hardPar.getChildren().size() - 1) {
                    int i = hardPar.getChildren().size() - 1;
                    for (; i > softPar.getIndexInParentsChildren(); i--) {
                        TextBlock tb = hardPar.getChildren().get(i);
                        hardPar.getChildren().remove(i);
                        tb.setParent(newHardPar);
                        newHardPar.add((BlockWithOwnHeight) tb);
                    }
                }

            }
        } // possibly add hard par

    }
}
