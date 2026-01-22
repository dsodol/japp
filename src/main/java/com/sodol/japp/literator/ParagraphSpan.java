package com.sodol.japp.literator;

/**
 * Text span for paragraph body (inside p).
 * Allows all text input.
 */
public class ParagraphSpan extends TextSpan {

    public ParagraphSpan() {
        super();
    }

    public ParagraphSpan(String text) {
        super(text);
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        if ("insertText".equals(inputType)) {
            syncInsertText(offset, data);
            return true;
        }
        // TODO: Handle Enter key - split paragraph
        // TODO: Handle Backspace at start - merge with previous
        return super.handleInput(inputType, data, offset);
    }
}
