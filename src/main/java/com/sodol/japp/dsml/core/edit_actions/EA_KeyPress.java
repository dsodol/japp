package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextRun;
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

        boolean isNavigation = event.keyCode == SWT.ARROW_RIGHT || event.keyCode == SWT.ARROW_LEFT
                || event.keyCode == SWT.ARROW_DOWN || event.keyCode == SWT.ARROW_UP
                || event.keyCode == SWT.HOME || event.keyCode == SWT.END;

        if (isNavigation) {
            handleNavigation();
            return;
        }

        SoftPar softPar = document.getFocusedSoftPar();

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

    private void handleNavigation() {
        boolean shift = (event.stateMask & SWT.SHIFT) != 0;
        boolean ctrl = (event.stateMask & SWT.CTRL) != 0;

        SoftPar softPar = document.getFocusedSoftPar();
        TextRun.CharBox caretBox = softPar.getCaretBox();

        if (!shift) {
            document.clearSelection();
        }

        if (shift && document.getSelectionAnchor() == null) {
            document.setSelectionAnchor(caretBox);
        }

        if (ctrl) {
            switch (event.keyCode) {
                case SWT.ARROW_RIGHT -> softPar.handleCtrlArrowRight();
                case SWT.ARROW_LEFT -> softPar.handleCtrlArrowLeft();
            }
        } else {
            switch (event.keyCode) {
                case SWT.ARROW_RIGHT -> softPar.handleArrowRight();
                case SWT.ARROW_LEFT -> softPar.handleArrowLeft();
                case SWT.ARROW_DOWN -> softPar.handleArrowDown();
                case SWT.ARROW_UP -> softPar.handleArrowUp();
                case SWT.HOME -> softPar.handleHome();
                case SWT.END -> softPar.handleEnd();
            }
        }

        if (shift) {
            document.updateSelection();
        }
    }
}
