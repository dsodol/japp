package com.sodol.japp.literator;

/**
 * Text span for document title (inside h1).
 * Blocks newlines - title must be single line.
 */
public class TitleSpan extends TextSpan {

    public TitleSpan() {
        super();
    }

    public TitleSpan(String text) {
        super(text);
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        // Block newlines in title
        if ("insertText".equals(inputType) && data.contains("\n")) {
            return false;
        }
        // TODO: Handle Enter key - move to first chapter/paragraph
        return super.handleInput(inputType, data, offset);
    }
}
