package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;

public class EA_DeleteSelection extends EditAction {
    public EA_DeleteSelection(DsmlGenericDocument document) {
        super(document);
    }

    @Override
    public void apply(EditContext editContext) {
        editContext.addDefaultUndoAction();
        document.deleteSelection();
    }
}
