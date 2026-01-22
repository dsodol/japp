package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * A span element that holds text content.
 * This is always a leaf element - text lives here.
 * Allows insertText input.
 */
public class TextRun extends BaseElement {

    public TextRun() {
        super("span");
    }

    public TextRun(String text) {
        super("span");
        setTextContent(text);
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        return "insertText".equals(inputType);
    }
}
