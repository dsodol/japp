package com.sodol.japp.dsml.core;

public class UndoEntryWholeDocument extends UndoEntry {
    protected String docHtml;

    public UndoEntryWholeDocument(DsmlGenericDocument doc) {
        super(doc);
        docHtml = doc.toHtml();
    }
}
