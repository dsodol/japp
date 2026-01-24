package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.InputResult;

/**
 * Text span for chapter heading (inside h2).
 * Blocks newlines - heading must be single line.
 */
public class ChapterHeadingSpan extends TextSpan {

    public ChapterHeadingSpan() {
        super();
    }

    public ChapterHeadingSpan(String text) {
        super(text);
    }

    @Override
    public InputResult handleInput(String inputType, String data, int offset) {
        // Block newlines in heading
        if ("insertText".equals(inputType) && data.contains("\n")) {
            return InputResult.block();
        }
        // TODO: Handle Enter key - create first paragraph in chapter
        return super.handleInput(inputType, data, offset);
    }
}
