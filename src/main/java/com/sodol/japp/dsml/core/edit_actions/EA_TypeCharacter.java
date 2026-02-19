package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;

public class EA_TypeCharacter extends EditAction {
    public char ch;

    public EA_TypeCharacter(DsmlGenericDocument document, char ch) {
        super(document);
        this.ch = ch;
    }

    @Override
    public void apply(EditContext editContext) {
        editContext.addDefaultUndoAction();
        document.getFocusedSoftPar().handleTyping(ch);
    }
}
