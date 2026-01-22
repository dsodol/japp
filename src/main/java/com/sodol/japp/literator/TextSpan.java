package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Base class for text-bearing span elements.
 * Maps to &lt;span&gt; in DOM. Always a leaf element.
 *
 * Subclasses provide semantic-specific behavior:
 * - TitleSpan: blocks newlines
 * - ChapterHeadingSpan: blocks newlines
 * - ParagraphSpan: allows newlines, handles Enter for paragraph splitting
 */
public class TextSpan extends BaseElement {

    public TextSpan() {
        super("span");
    }

    public TextSpan(String text) {
        super("span");
        setTextContent(text);
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        if ("insertText".equals(inputType)) {
            syncInsertText(offset, data);  // Self-editing: span does its own sync
            return true;
        }
        return false;
    }
}
