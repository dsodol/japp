package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Contenteditable div that serves as the editing region.
 * Contains all document content elements (Title, Chapters, Paragraphs).
 */
public class EditorDiv extends BaseElement {

    public EditorDiv() {
        super("div");
        setId("___internal_id_editor");
        setAttribute("contenteditable", "true");
        setAttribute("spellcheck", "false");
    }
}
