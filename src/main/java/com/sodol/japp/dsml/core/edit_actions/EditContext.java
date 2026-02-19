package com.sodol.japp.dsml.core.edit_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.UndoAction;
import com.sodol.japp.dsml.core.UndoEntry;
import com.sodol.japp.dsml.core.undo_actions.DefaultUndoAction;
import com.sodol.japp.dsml.core.undo_actions.UndoActionWholeDocument;

public class EditContext {
    protected DsmlGenericDocument document;
    protected UndoEntry undoEntry;

    public EditContext(DsmlGenericDocument document) {
        this.document = document;
        this.undoEntry = new UndoEntry(document);
    }

    public void addUndoAction(UndoAction undoAction) {
        undoEntry.addUndoAction(undoAction);
        document.setRecalcNeeded(true);
    }

    public void addDefaultUndoAction() {
        UndoAction ua = new DefaultUndoAction();
        addUndoAction(ua);
    }

    public UndoEntry getUndoEntry() {
        return undoEntry;
    }
}
