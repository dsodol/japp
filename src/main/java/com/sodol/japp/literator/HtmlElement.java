package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Root HTML element for Literator documents.
 */
public class HtmlElement extends BaseElement {

    public HtmlElement() {
        super("html");
        setId("___internal_id_html");
    }
}
