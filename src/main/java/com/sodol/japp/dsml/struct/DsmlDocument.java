package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.ui.IDrawingSurface;

public class DsmlDocument extends Document {

    protected DocumentTitle documentTitle;

    public DsmlDocument(IDrawingSurface drawingSurface) {
        super(drawingSurface);
    }

    public void initNewEmptyDocument() {
        //documentTitle = new DocumentTitle(this);
        //documentTitle.setText("Document title");
        //new Chapters(this);
        SoftPar softPar = new SoftPar(this);
        softPar.setText("There has to be six of them, OK? Two to paint and four to blow on it to get it dry. On account of the next picture coming down, see. That's because every time this handle here.");
        //softPar.setText("abc");
    }
}
