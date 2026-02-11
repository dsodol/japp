package com.sodol.japp.dsml.core;

public class EOL extends TextRun {

    public EOL(SoftPar parent, String id) {
        super(parent, id);
        append("↵");
    }

    @Override
    public CharBox createCharBox(char ch) {
        return new EolCharBox(ch);
    }

    public class EolCharBox extends TextRun.CharBox {

        public EolCharBox(char ch) {
            super(ch);
        }

    }

}
