package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;

public class EditAction {

    protected DsmlGenericDocument document;

    public EditAction(DsmlGenericDocument document) {
        this.document = document;
    }

    public void apply(EditContext editContext) {

    }
}
