package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;

/**
 * Base class for text-bearing span elements.
 * Maps to &lt;span&gt; in DOM. Always a leaf element.
 *
 * Subclasses provide semantic-specific behavior:
 * - TitleSpan: blocks newlines
 * - ChapterHeadingSpan: blocks newlines
 * - ParagraphSpan: allows newlines, handles Enter for paragraph splitting
 */
public class TextSpan extends BaseElement {

    public TextSpan() {
        super("span");
    }

    public TextSpan(String text) {
        super("span");
        setTextContent(text);
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        if ("insertText".equals(inputType)) {
            syncInsertText(offset, data);
            return true;
        }
        if ("deleteContentBackward".equals(inputType)) {
            if (offset > 0) {
                syncDeleteText(offset - 1, 1);
                return true;
            }
            return false;  // At start of element, block
        }
        if ("deleteContentForward".equals(inputType)) {
            String content = getTextContent();
            if (offset < content.length()) {
                syncDeleteText(offset, 1);
                return true;
            }
            return false;  // At end of element, block
        }
        return false;
    }
}
