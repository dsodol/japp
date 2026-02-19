package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.core.undo_actions.DefaultUndoAction;
import com.sodol.japp.dsml.core.undo_actions.UndoActionWholeDocument;

import java.util.ArrayList;
import java.util.List;

public class UndoEntry {

    protected DsmlGenericDocument document;

    protected CharBoxLocation caretBox;
    protected CharBoxLocation selectionAnchor;
    protected CharBoxLocation selectionStart;
    protected CharBoxLocation selectionEnd;

    protected List<UndoAction> undoActions = new ArrayList<>();

    public UndoEntry(DsmlGenericDocument doc) {

        this.document = doc;

        if (doc.focusedSoftPar != null) {
            this.caretBox = doc.focusedSoftPar.caretBox.getLocation();
        }

        if (doc.selectionAnchor != null) {
            this.selectionAnchor = doc.selectionAnchor.getLocation();
        }

        if (doc.selectionRange != null) {
            this.selectionStart = doc.selectionRange.start.getLocation();
            this.selectionEnd = doc.selectionRange.end.getLocation();
        }

    }

    public void restore() {
        for (int i = undoActions.size() - 1; i >= 0; i--) {
            UndoAction undoAction = undoActions.get(i);
            undoAction.restore(document);
        }
        restoreCaret();
    }

    protected void restoreCaret() {
        if (caretBox != null) {
            TextBlock block = document.getByPath(caretBox.path);
            if (block instanceof SoftPar sp) {
                document.focusedSoftPar = sp;
                sp.caretBox = sp.getCharBoxAt(caretBox.pos);
            }
        }
    }

    public CharBoxLocation getCaretBox() {
        return caretBox;
    }

    public CharBoxLocation getSelectionAnchor() {
        return selectionAnchor;
    }

    public CharBoxLocation getSelectionEnd() {
        return selectionEnd;
    }

    public CharBoxLocation getSelectionStart() {
        return selectionStart;
    }

    public List<UndoAction> getUndoActions() {
        return undoActions;
    }

    public void addUndoAction(UndoAction undoAction) {
        if (undoAction instanceof DefaultUndoAction) {
            undoAction = new UndoActionWholeDocument(document);
        }
        if (undoAction instanceof UndoActionWholeDocument) {
            if (undoActions.size() == 1 && undoActions.getFirst() instanceof UndoActionWholeDocument) {
                return;
            } else {
                undoActions.clear();
                undoAction = new UndoActionWholeDocument(document);
            }
        }
        undoActions.add(undoAction);
    }

    public void addDefaultUndoAction() {
        UndoAction ua = new DefaultUndoAction();
        addUndoAction(ua);
    }


}
