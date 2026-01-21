package com.sodol.japp.subapps.webview2.ds_html_tree;

import java.util.List;

/**
 * Interface for DOM elements in the transactional tree.
 *
 * Implemented by:
 * - Element: committed tree node (internal)
 * - TransactionElement: view that overlays pending changes
 */
public interface IElement {

    /**
     * Returns the HTML tag name (e.g., "div", "span", "ul").
     */
    String getTagName();

    /**
     * Returns the auto-generated unique ID (e.g., "ds-1", "ds-42").
     * This ID is used for JavaScript DOM operations.
     */
    String getId();

    /**
     * Sets an attribute value. Creates the attribute if it doesn't exist.
     * @param name attribute name (e.g., "class", "href")
     * @param value attribute value
     */
    void setAttribute(String name, String value);

    /**
     * Gets an attribute value.
     * @param name attribute name
     * @return attribute value, or null if not set
     */
    String getAttribute(String name);

    /**
     * Removes an attribute.
     * @param name attribute name to remove
     */
    void removeAttribute(String name);

    /**
     * Sets the text content of this element.
     * @param text the text content
     */
    void setTextContent(String text);

    /**
     * Gets the text content of this element.
     * @return text content, or empty string if none
     */
    String getTextContent();

    /**
     * Returns the parent element.
     * @return parent, or null if this is the root
     */
    IElement getParent();

    /**
     * Returns all child elements.
     * @return list of children (may be empty, never null)
     */
    List<IElement> getChildren();

    /**
     * Finds a child element by its ID.
     * @param id the element ID to find
     * @return the child element, or null if not found
     */
    IElement getChildById(String id);

    /**
     * Creates and adds a new child element.
     * @param tagName the HTML tag name for the new element
     * @return the newly created child element
     */
    IElement addChild(String tagName);

    /**
     * Removes this element from its parent.
     * Also removes all descendants.
     * @throws IllegalStateException if this is the root element
     */
    void remove();
}
