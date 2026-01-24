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

    @Override
    public boolean handleInputWithSelection(String inputType, String data,
            int anchorOffset, String focusElementId, int focusOffset) {
        // Only handle same-element selections
        if (!getId().equals(focusElementId)) {
            return false;  // Cross-element selection not supported yet
        }

        int start = Math.min(anchorOffset, focusOffset);
        int end = Math.max(anchorOffset, focusOffset);
        int length = end - start;

        if ("deleteContentBackward".equals(inputType) || "deleteContentForward".equals(inputType)) {
            syncDeleteText(start, length);
            return true;
        }
        if ("insertText".equals(inputType)) {
            // Delete selection, then insert
            syncDeleteText(start, length);
            syncInsertText(start, data);
            return true;
        }
        return false;
    }
}
