package com.sodol.japp.dsml;

public class EOL extends TextRun {
    public EOL(SoftPar parent) {
        super(parent);
        append("\n");
    }
}
