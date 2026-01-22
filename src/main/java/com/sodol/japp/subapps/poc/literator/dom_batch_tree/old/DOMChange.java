package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

/**
 * Records a single change to the DOM tree.
 * Used by DOMBatchTree to track mutations for JavaScript generation.
 */
public class DOMChange {

    public enum ChangeType {
        CREATE,
        REMOVE,
        SET_ATTRIBUTE,
        REMOVE_ATTRIBUTE,
        SET_TEXT
    }

    private final ChangeType type;
    private final BaseElement element;
    private final BaseElement parent;      // For CREATE/REMOVE
    private final int childIndex;          // For CREATE - position in parent's children
    private final String attributeName;    // For SET_ATTRIBUTE/REMOVE_ATTRIBUTE
    private final String attributeValue;   // For SET_ATTRIBUTE
    private final String textContent;      // For SET_TEXT

    private DOMChange(ChangeType type, BaseElement element, BaseElement parent, int childIndex,
                      String attributeName, String attributeValue, String textContent) {
        this.type = type;
        this.element = element;
        this.parent = parent;
        this.childIndex = childIndex;
        this.attributeName = attributeName;
        this.attributeValue = attributeValue;
        this.textContent = textContent;
    }

    public static DOMChange create(BaseElement element, BaseElement parent, int childIndex) {
        return new DOMChange(ChangeType.CREATE, element, parent, childIndex, null, null, null);
    }

    public static DOMChange remove(BaseElement element, BaseElement formerParent) {
        return new DOMChange(ChangeType.REMOVE, element, formerParent, -1, null, null, null);
    }

    public static DOMChange setAttribute(BaseElement element, String name, String value) {
        return new DOMChange(ChangeType.SET_ATTRIBUTE, element, null, -1, name, value, null);
    }

    public static DOMChange removeAttribute(BaseElement element, String name) {
        return new DOMChange(ChangeType.REMOVE_ATTRIBUTE, element, null, -1, name, null, null);
    }

    public static DOMChange setText(BaseElement element, String text) {
        return new DOMChange(ChangeType.SET_TEXT, element, null, -1, null, null, text);
    }

    public ChangeType getType() {
        return type;
    }

    public BaseElement getElement() {
        return element;
    }

    public BaseElement getParent() {
        return parent;
    }

    public int getChildIndex() {
        return childIndex;
    }

    public String getAttributeName() {
        return attributeName;
    }

    public String getAttributeValue() {
        return attributeValue;
    }

    public String getTextContent() {
        return textContent;
    }

    @Override
    public String toString() {
        switch (type) {
            case CREATE:
                return "CREATE " + element.getTagName() + "#" + element.getId() + " -> " + parent.getId() + "[" + childIndex + "]";
            case REMOVE:
                return "REMOVE " + element.getTagName() + "#" + element.getId();
            case SET_ATTRIBUTE:
                return "SET_ATTR " + element.getId() + "." + attributeName + "='" + attributeValue + "'";
            case REMOVE_ATTRIBUTE:
                return "REMOVE_ATTR " + element.getId() + "." + attributeName;
            case SET_TEXT:
                return "SET_TEXT " + element.getId() + "='" + (textContent.length() > 20 ? textContent.substring(0, 20) + "..." : textContent) + "'";
            default:
                return "UNKNOWN";
        }
    }
}
