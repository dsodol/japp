package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * A paragraph element.
 * Contains ParagraphSpan (and potentially format wrappers like Bold, Italic).
 */
public class Paragraph extends BaseElement {

    public Paragraph() {
        super("p");
    }

    public Paragraph(String text) {
        super("p");
        addChild(new ParagraphSpan(text));
    }
}
