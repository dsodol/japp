package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

/**
 * Represents a single DOM change for JS sync.
 */
public class DOMChange {

    public enum Type {
        CREATE,
        REMOVE,
        SET_ATTRIBUTE,
        REMOVE_ATTRIBUTE,
        SET_TEXT
    }

    private final Type type;
    private final BaseElement element;
    private final BaseElement parent;
    private final int childIndex;
    private final String attributeName;
    private final String attributeValue;

    private DOMChange(Type type, BaseElement element, BaseElement parent, int childIndex,
                       String attributeName, String attributeValue) {
        this.type = type;
        this.element = element;
        this.parent = parent;
        this.childIndex = childIndex;
        this.attributeName = attributeName;
        this.attributeValue = attributeValue;
    }

    public static DOMChange create(BaseElement element, BaseElement parent, int childIndex) {
        return new DOMChange(Type.CREATE, element, parent, childIndex, null, null);
    }

    public static DOMChange remove(BaseElement element, BaseElement formerParent) {
        return new DOMChange(Type.REMOVE, element, formerParent, -1, null, null);
    }

    public static DOMChange setAttribute(BaseElement element, String name, String value) {
        return new DOMChange(Type.SET_ATTRIBUTE, element, null, -1, name, value);
    }

    public static DOMChange removeAttribute(BaseElement element, String name) {
        return new DOMChange(Type.REMOVE_ATTRIBUTE, element, null, -1, name, null);
    }

    public static DOMChange setText(BaseElement element) {
        return new DOMChange(Type.SET_TEXT, element, null, -1, null, null);
    }

    public Type getType() {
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
}
