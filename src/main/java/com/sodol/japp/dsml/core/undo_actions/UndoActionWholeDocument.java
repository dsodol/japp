package com.sodol.japp.dsml.core.undo_actions;

import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.UndoAction;
import com.sodol.japp.dsml.dsml_parser.DSML_Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class UndoActionWholeDocument extends UndoAction {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected String docHtml;

    public UndoActionWholeDocument(DsmlGenericDocument doc) {
        docHtml = doc.toHtml();
    }

    @Override
    public void restore(DsmlGenericDocument doc) {
        doc.getChildren().clear();
        DSML_Parser.parse(docHtml, doc);
    }
}
