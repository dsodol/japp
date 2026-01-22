package com.sodol.japp.literator;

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
    public boolean handleInput(String inputType, String data, int offset) {
        if ("insertText".equals(inputType)) {
            if (data.contains("\n")) {
                return false;  // Block newlines in heading
            }
            syncInsertText(offset, data);
            return true;
        }
        // TODO: Handle Enter key - create first paragraph in chapter
        return super.handleInput(inputType, data, offset);
    }
}
