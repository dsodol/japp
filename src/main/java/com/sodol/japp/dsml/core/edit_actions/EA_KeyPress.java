package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.SoftPar;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

public class EA_KeyPress extends EditAction {
    protected Event event;

    public EA_KeyPress(DsmlGenericDocument document, Event event) {
        super(document);
        this.event = event;
    }

    @Override
    public void apply(EditContext editContext) {

        SoftPar softPar = document.getFocusedSoftPar();

        if (event.keyCode == SWT.ARROW_LEFT && (event.stateMask & SWT.SHIFT) == 0) {
            document.clearSelection();
            softPar.handleArrowLeft();
            return;
        }

        if (event.keyCode == SWT.BS) {
            EditAction ea = new EA_Backspace(document);
            document.addEditAction(ea);
            return;
        }

        if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 0) {

            if (document.hasSelection()) {
                EditAction ea = new EA_DeleteSelection(document);
                document.addEditAction(ea);
            }

            EditAction ea = new EA_CR(document);
            document.addEditAction(ea);
            return;
        }

        if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 1) {
            EditAction ea = new EA_CR_Shift(document);
            document.addEditAction(ea);
            return;
        }

        if (event.character >= 0x20) {
            document.addEditAction(new EA_TypingKeyPress(document, event.character));
        }
    }
}
