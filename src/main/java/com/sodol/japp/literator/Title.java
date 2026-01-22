package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Document title container.
 * Contains a TitleHeading (h1) with the title text.
 */
public class Title extends BaseElement {

    public Title(String text) {
        super("div");
        setAttribute("data-doc-type", "title");
        addChild(new TitleHeading(text));
    }
}
