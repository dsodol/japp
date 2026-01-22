package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * An h1 element that contains the document title text.
 * Always contains exactly one TextRun.
 */
public class TitleHeading extends BaseElement {

    public TitleHeading(String text) {
        super("h1");
        addChild(new TextRun(text));
    }
}
