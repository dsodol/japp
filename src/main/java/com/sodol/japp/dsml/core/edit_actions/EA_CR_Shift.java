package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.SoftPar;

public class EA_CR_Shift extends EditAction {
    public EA_CR_Shift(DsmlGenericDocument document) {
        super(document);
    }

    @Override
    public void apply(EditContext editContext) {
        SoftPar softPar = document.getFocusedSoftPar();
        if (softPar == null) {
            return;
        }

        if (!(softPar.getParent() instanceof HardPar hardPar)) {
            return;
        }

        editContext.addDefaultUndoAction();
        document.setRecalcNeeded(true);

        // Create new SoftPar in same HardPar, after current one
        int index = softPar.getIndexInParentsChildren();
        SoftPar newSoftPar = new SoftPar(hardPar, null);
        newSoftPar.setHorizontalAlignment(hardPar.getHorizontalAlignment());
        hardPar.insertChildAt(index + 1, newSoftPar, true);

        // Move focus to new SoftPar
        document.setFocusedSoftPar(newSoftPar);
        newSoftPar.onFocusReceived();

        // If caret not at end, split text to new SoftPar
        if (softPar.getCaretBox() != softPar.getLastCharBox()) {
            softPar.split(softPar.getCaretBox(), newSoftPar);
            newSoftPar.onFocusReceived();
        }
    }
}
