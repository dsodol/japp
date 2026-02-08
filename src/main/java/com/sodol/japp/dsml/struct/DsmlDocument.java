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
        softPar.setText("May You Live in Interesting Times.");

        softPar = new SoftPar(this);
        softPar.setText("Fate always wins. Most of the gods throw dice but Fate plays chess, and you don't find out until too late that he's been using two queens all along.");

        softPar = new SoftPar(this);
        softPar.setText("It was, as always, a matter of protocol. Of discretion. Of careful etiquette. Of, ultimately, alcohol. Or at least the illusion of alcohol.");
        //softPar.setText("abc");

        // Initial document setup should not be undoable
        getUndoStack().clear();
    }
}
