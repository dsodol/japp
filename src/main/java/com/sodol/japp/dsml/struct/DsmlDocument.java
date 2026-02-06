package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.ui.IDrawingSurface;

public class DsmlDocument extends Document {

    protected DocumentTitle documentTitle;

    public DsmlDocument(IDrawingSurface drawingSurface) {
        super(drawingSurface);
    }

    public void initNewEmptyDocument() {
        documentTitle = new DocumentTitle(this);
        documentTitle.setText("Document title");
        new Chapters(this);

    }
}
