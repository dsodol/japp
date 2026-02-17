package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.dsml_parser.DSML_Parser;

public class UndoEntryWholeDocument extends UndoEntry {
    protected String docHtml;

    public UndoEntryWholeDocument(DsmlGenericDocument doc) {
        super(doc);
        docHtml = doc.toHtml();
    }

    @Override
    public void restore(DsmlGenericDocument doc) {
        doc.getChildren().clear();
        DSML_Parser.parse(docHtml, doc);
        restoreCaret(doc);
    }
}
