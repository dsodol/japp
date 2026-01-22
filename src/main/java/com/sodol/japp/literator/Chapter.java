package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * A chapter container.
 * Contains a ChapterHeading (h2) followed by Paragraphs.
 */
public class Chapter extends BaseElement {

    public Chapter(String headingText, String... paragraphTexts) {
        super("div");
        setAttribute("data-doc-type", "chapter");
        addChild(new ChapterHeading(headingText));
        for (String text : paragraphTexts) {
            addChild(new Paragraph(text));
        }
    }
}
