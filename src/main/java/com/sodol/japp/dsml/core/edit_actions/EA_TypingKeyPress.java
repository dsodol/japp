package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;

public class EA_TypingKeyPress extends EditAction {
    protected char ch;

    public EA_TypingKeyPress(DsmlGenericDocument document, char ch) {
        super(document);
        this.ch = ch;
    }

    @Override
    public void apply(EditContext editContext) {
        if (document.getSelectionRange() != null) {
            document.addEditAction(new EA_DeleteSelection(document));
        }
        document.addEditAction(new EA_TypeCharacter(document, ch));
    }
}
