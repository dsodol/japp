package com.sodol.japp.dsml.core;

public abstract class UndoEntry {
    CharBoxLocation caretBox;
    CharBoxLocation selectionAnchor;
    CharBoxLocation selectionStart;
    CharBoxLocation selectionEnd;

    public UndoEntry(DsmlGenericDocument doc) {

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

    public abstract void restore(DsmlGenericDocument doc);

    protected void restoreCaret(DsmlGenericDocument doc) {
        if (caretBox != null) {
            TextBlock block = doc.getByPath(caretBox.path);
            if (block instanceof SoftPar sp) {
                doc.focusedSoftPar = sp;
                sp.caretBox = sp.getCharBoxAt(caretBox.pos);
            }
        }
    }
}
