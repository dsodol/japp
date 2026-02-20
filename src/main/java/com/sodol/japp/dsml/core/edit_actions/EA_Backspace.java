package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.*;

public class EA_Backspace extends EditAction {
    public EA_Backspace(DsmlGenericDocument document) {
        super(document);
    }

    @Override
    public void apply(EditContext editContext) {

        if (document.hasSelection()) {
            EditAction ea = new EA_DeleteSelection(document);
            document.addEditAction(ea);
            return;
        }

        SoftPar softPar = document.getFocusedSoftPar();

        if (softPar == null) {
            return;
        }

        AncestorChain ancestorChain = document.getFocusedSoftPar().getAncestorChain();

        // join hardpars
        if (ancestorChain.getSize() > 2) {

            AncestorChainItem softParItem = ancestorChain.getLast();
            if (softParItem.getPrev().block instanceof HardPar hardPar && softPar.getCaretBox().isFirst()
                    && softPar.getIndexInParentsChildren() == 0) {


                StructuralBlock sb = (StructuralBlock) hardPar.getParent();

                int index = hardPar.getIndexInParentsChildren();
                if (index > 0 && sb.getChildren().get(index - 1) instanceof HardPar prevHardPar) {

                    editContext.addDefaultUndoAction();

                    for (int i = 0; i < hardPar.getChildren().size(); i++) {
                        BlockWithOwnHeight child = hardPar.getChildren().get(i);
                        child.setParent(prevHardPar);
                        prevHardPar.getChildren().add(child);
                    }

                    sb.removeChild(hardPar, false);

                    return;

                }

            }
        } // possibly join hard pars

        // join soft pars
        if (softPar.getCaretBox().isFirst() && softPar.getParent() instanceof HardPar hardPar) {
            int i = softPar.getIndexInParentsChildren();

            if (i > 0 && hardPar.getChildren().get(i - 1) instanceof SoftPar prevSoftPar) {

                editContext.addDefaultUndoAction();

                TextRun.CharBox box = document.joinSoftPars(prevSoftPar, softPar);
                prevSoftPar.setCaretBox(box);
                document.setFocusedSoftPar(prevSoftPar);
            }

            return;
        } // possibly join soft pars

    }
}
