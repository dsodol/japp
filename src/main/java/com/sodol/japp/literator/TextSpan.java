package com.sodol.japp.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMOp;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.InputResult;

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

    // === Caret targeting ===

    @Override
    public boolean isCaretTarget() {
        return true;
    }

    @Override
    public BaseElement getCaretTarget() {
        return this;
    }

    // === Input handling ===

    private boolean isJavaControlledMode() {
        return getTree() != null && getTree().isJavaControlledMode();
    }

    @Override
    public InputResult handleInput(String inputType, String data, int offset) {
        if ("insertText".equals(inputType)) {
            String currentText = getTextContent();

            if (isJavaControlledMode()) {
                // Java handles everything — update model, return ops for sync execution
                if (currentText.isEmpty()) {
                    setTextContent(data);
                    return InputResult.handled(
                        new DOMOp.SetText(getId(), data),
                        new DOMOp.SetCaret(getId(), data.length())
                    );
                } else {
                    insertTextInLine(0, offset, data);
                    return InputResult.handled(
                        new DOMOp.InsertText(getId(), offset, data),
                        new DOMOp.SetCaret(getId(), offset + data.length())
                    );
                }
            }

            // Old mode: browser handles non-empty elements
            if (currentText.isEmpty()) {
                setTextContent(data);
                return InputResult.handled(
                    new DOMOp.SetText(getId(), data),
                    new DOMOp.SetCaret(getId(), data.length())
                );
            }
            syncInsertText(offset, data);
            return InputResult.allow();
        }

        if ("deleteContentBackward".equals(inputType)) {
            if (isJavaControlledMode()) {
                if (offset > 0) {
                    deleteTextInLine(0, offset - 1, 1);
                    return InputResult.handled(
                        new DOMOp.DeleteText(getId(), offset - 1, 1),
                        new DOMOp.SetCaret(getId(), offset - 1)
                    );
                }
                return InputResult.block();
            }

            // Old mode
            if (offset > 0) {
                syncDeleteText(offset - 1, 1);
                return InputResult.allow();
            }
            return InputResult.block();
        }

        if ("deleteContentForward".equals(inputType)) {
            String content = getTextContent();
            if (isJavaControlledMode()) {
                if (offset < content.length()) {
                    deleteTextInLine(0, offset, 1);
                    return InputResult.handled(
                        new DOMOp.DeleteText(getId(), offset, 1),
                        new DOMOp.SetCaret(getId(), offset)
                    );
                }
                return InputResult.block();
            }

            // Old mode
            if (offset < content.length()) {
                syncDeleteText(offset, 1);
                return InputResult.allow();
            }
            return InputResult.block();
        }

        return InputResult.block();
    }

    @Override
    public InputResult handleInputWithSelection(String inputType, String data,
            int anchorOffset, String focusElementId, int focusOffset) {
        // Only handle same-element selections
        if (!getId().equals(focusElementId)) {
            return InputResult.block();
        }

        int start = Math.min(anchorOffset, focusOffset);
        int end = Math.max(anchorOffset, focusOffset);
        int length = end - start;

        if (isJavaControlledMode()) {
            if ("deleteContentBackward".equals(inputType) || "deleteContentForward".equals(inputType)) {
                deleteTextInLine(0, start, length);
                return InputResult.handled(
                    new DOMOp.DeleteText(getId(), start, length),
                    new DOMOp.SetCaret(getId(), start)
                );
            }
            if ("insertText".equals(inputType)) {
                // Delete selection, then insert
                deleteTextInLine(0, start, length);
                insertTextInLine(0, start, data);
                return InputResult.handled(
                    new DOMOp.DeleteText(getId(), start, length),
                    new DOMOp.InsertText(getId(), start, data),
                    new DOMOp.SetCaret(getId(), start + data.length())
                );
            }
            return InputResult.block();
        }

        // Old mode
        if ("deleteContentBackward".equals(inputType) || "deleteContentForward".equals(inputType)) {
            syncDeleteText(start, length);
            return InputResult.allow();
        }
        if ("insertText".equals(inputType)) {
            syncDeleteText(start, length);
            syncInsertText(start, data);
            return InputResult.allow();
        }
        return InputResult.block();
    }
}
