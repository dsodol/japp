package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

/**
 * Represents a text node in the DOM tree.
 *
 * Unlike regular elements, TextNode has no tags — it renders as plain text.
 * The tagName "#text" is internal identity only, never rendered.
 *
 * Line count: just content lines (no +2 for open/close tags).
 */
public class TextNode extends BaseElement {

    public static final String TAG_NAME = "#text";

    public TextNode(String text) {
        super(TAG_NAME);
        if (text != null && !text.isEmpty()) {
            setTextContent(text);
        }
    }

    /**
     * TextNode has no tags, so line count is just content lines.
     */
    @Override
    public int getOwnLineCount() {
        int contentLineCount = getContentLines().size();
        return contentLineCount > 0 ? contentLineCount : 1;  // at least 1 line for empty text
    }
}
