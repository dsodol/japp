package com.sodol.japp.dsml.core;

import com.sodol.japp.ui.IDrawingSurface;

public class DsmlDocument extends DsmlGenericDocument {
    public DsmlDocument(IDrawingSurface drawingSurface) {
        super(drawingSurface);
    }

    public void initNewEmptyDocument() {
        HardPar hardPar = new HardPar(this, null);
        add(hardPar);
        SoftPar softPar = new SoftPar(hardPar, null);
        hardPar.add(softPar);

        // Initial document setup should not be undoable
        getUndoStack().clear();
    }

}
