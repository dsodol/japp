package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import java.util.List;
import java.util.Map;

/**
 * Represents a DOM element.
 */
public interface IElement {

    /**
     * Returns the unique identifier for this element.
     * Always present once the element is attached to a tree.
     */
    String getId();

    /**
     * Returns the tag name (div, span, h1, etc.).
     */
    String getTagName();

    /**
     * Returns the attributes as a map of name to value.
     * The returned map should not be modified directly.
     */
    Map<String, String> getAttributes();

    /**
     * Returns the text content buffer of this element.
     * Callers should use .toString() if they need a String.
     */
    StringBuffer getTextContent();

    /**
     * Returns the child elements.
     * The returned list should not be modified directly.
     */
    List<? extends IElement> getChildren();

    /**
     * Returns the parent element, or null if this is the root or detached.
     */
    IElement getParent();

    /**
     * Handle input event from the browser.
     * @param inputType The input type (e.g., "insertText", "insertParagraph", "deleteContentBackward")
     * @param data The input data (e.g., the character for insertText)
     * @param offset The caret offset within this element's text content
     * @return true to allow the input, false to block it
     */
    boolean handleInput(String inputType, String data, int offset);
}
