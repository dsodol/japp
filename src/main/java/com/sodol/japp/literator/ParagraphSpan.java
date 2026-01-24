package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.InputResult;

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
    public InputResult handleInput(String inputType, String data, int offset) {
        // TODO: Handle Enter key - split paragraph
        // TODO: Handle Backspace at start - merge with previous
        return super.handleInput(inputType, data, offset);
    }
}
