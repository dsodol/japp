package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * HTML head element for Literator documents.
 * Contains styles, scripts, and metadata.
 */
public class HeadElement extends BaseElement {

    public HeadElement() {
        super("head");
        setId("___internal_id_head");
    }
}
