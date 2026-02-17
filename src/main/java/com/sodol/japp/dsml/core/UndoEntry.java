package com.sodol.japp.dsml.core;

public class UndoEntry {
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
}
