package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.ui.IDrawingSurface;

public class DsmlDocument extends Document {
    public DsmlDocument(IDrawingSurface drawingSurface) {
        super(drawingSurface);

        new Title(this);
    }
}
