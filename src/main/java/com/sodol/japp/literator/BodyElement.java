package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * HTML body element for Literator documents.
 * Contains the editor and document content.
 */
public class BodyElement extends BaseElement {

    public BodyElement() {
        super("body");
        setId("___internal_id_body");
    }
}
