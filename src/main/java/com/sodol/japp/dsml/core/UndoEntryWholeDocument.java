package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.dsml_parser.DSML_Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class UndoEntryWholeDocument extends UndoEntry {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected String docHtml;

    public UndoEntryWholeDocument(DsmlGenericDocument doc) {
        super(doc);
        docHtml = doc.toHtml();
        //log.info(docHtml);
    }

    @Override
    public void restore(DsmlGenericDocument doc) {
        doc.getChildren().clear();
        DSML_Parser.parse(docHtml, doc);
        restoreCaret(doc);
    }
}
