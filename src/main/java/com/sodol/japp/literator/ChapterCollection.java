package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Container for chapters.
 * Contains multiple Chapter elements.
 */
public class ChapterCollection extends BaseElement {

    public ChapterCollection() {
        super("div");
        setAttribute("data-doc-type", "chapters");
    }

    public void addChapter(String headingText, String... paragraphTexts) {
        addChild(new Chapter(headingText, paragraphTexts));
    }
}
