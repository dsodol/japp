package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * An h2 element that contains the chapter title text.
 * Always contains exactly one ChapterHeadingSpan.
 */
public class ChapterHeading extends BaseElement {

    public ChapterHeading(String text) {
        super("h2");
        addChild(new ChapterHeadingSpan(text));
    }
}
