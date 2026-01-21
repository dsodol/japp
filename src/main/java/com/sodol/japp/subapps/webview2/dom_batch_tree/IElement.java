package com.sodol.japp.subapps.webview2.dom_batch_tree;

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
}
