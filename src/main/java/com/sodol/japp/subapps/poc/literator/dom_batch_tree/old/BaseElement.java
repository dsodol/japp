package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.IElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Concrete implementation of IElement.
 * Tracks mutations and notifies the owning tree when attached.
 */
public class BaseElement implements IElement {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private String id;
    private final String tagName;
    private final Map<String, String> attributes;
    private final StringBuffer textContent;
    private final List<BaseElement> children;
    private BaseElement parent;
    private DOMBatchTree tree;

    public BaseElement(String tagName) {
        this.tagName = tagName;
        this.attributes = new LinkedHashMap<>();
        this.children = new ArrayList<>();
        this.textContent = new StringBuffer();
    }

    // === IElement implementation ===

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getTagName() {
        return tagName;
    }

    @Override
    public Map<String, String> getAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    @Override
    public StringBuffer getTextContent() {
        return textContent;
    }

    @Override
    public List<BaseElement> getChildren() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public BaseElement getParent() {
        return parent;
    }

    @Override
    public boolean handleInput(String inputType, String data, int offset) {
        return false;  // block by default
    }

    // === Mutation methods ===

    public void setAttribute(String name, String value) {
        if (name == null) {
            throw new IllegalArgumentException("Attribute name cannot be null");
        }
        if (value == null) {
            removeAttribute(name);
            return;
        }
        String oldValue = attributes.put(name, value);
        if (tree != null && !value.equals(oldValue)) {
            tree.recordSetAttribute(this, name, value);
        }
    }

    public void removeAttribute(String name) {
        if (name == null) {
            return;
        }
        String oldValue = attributes.remove(name);
        if (tree != null && oldValue != null) {
            tree.recordRemoveAttribute(this, name);
        }
    }

    public String getAttribute(String name) {
        return attributes.get(name);
    }

    public boolean hasAttribute(String name) {
        return attributes.containsKey(name);
    }

    public void setTextContent(String text) {
        String newText = text == null ? "" : text;
        if (!newText.equals(textContent.toString())) {
            textContent.setLength(0);
            textContent.append(newText);
            if (tree != null) {
                tree.recordSetText(this, newText);
            }
        }
    }

    /**
     * Browser-sync insert: updates model without recording to changeLog.
     * Called when browser proposes insert and Java approves.
     * Throws IndexOutOfBoundsException if offset invalid (reveals sync bugs).
     */
    public void syncInsertText(int offset, String text) {
        textContent.insert(offset, text);
        if (tree != null) {
            tree.notifyTextInsert(this, offset, text);
        }
    }

    /**
     * Browser-sync delete: updates model without recording to changeLog.
     * Called when browser proposes delete and Java approves.
     * Throws IndexOutOfBoundsException if offset/length invalid (reveals sync bugs).
     */
    public void syncDeleteText(int offset, int length) {
        textContent.delete(offset, offset + length);
        if (tree != null) {
            tree.notifyTextDelete(this, offset, length);
        }
    }

    public void addChild(BaseElement child) {
        insertChildAt(children.size(), child);
    }

    public void insertChildAt(int index, BaseElement child) {
        // if (log.isTraceEnabled()) {
        //     log.trace("insertChildAt({}, {}) on {}#{}, tree={}", index, child, tagName, id, tree != null);
        // }
        if (child == null) {
            throw new IllegalArgumentException("Child cannot be null");
        }
        if (child.parent != null) {
            child.parent.removeChild(child);
        }

        child.parent = this;
        children.add(index, child);

        if (tree != null) {
            // if (log.isTraceEnabled()) {
            //     log.trace("  -> attaching child to tree");
            // }
            child.attachToTree(tree, index);
        }
        // else if (log.isTraceEnabled()) {
        //     log.trace("  -> tree is null, child not attached");
        // }
    }

    public void insertChildAfter(BaseElement after, BaseElement child) {
        int index = children.indexOf(after);
        if (index < 0) {
            throw new IllegalArgumentException("'after' element is not a child of this element");
        }
        insertChildAt(index + 1, child);
    }

    public void insertChildBefore(BaseElement before, BaseElement child) {
        int index = children.indexOf(before);
        if (index < 0) {
            throw new IllegalArgumentException("'before' element is not a child of this element");
        }
        insertChildAt(index, child);
    }

    public void removeChild(BaseElement child) {
        if (child == null || child.parent != this) {
            return;
        }
        int index = children.indexOf(child);
        if (index >= 0) {
            children.remove(index);
            BaseElement formerParent = child.parent;
            child.parent = null;

            if (child.tree != null) {
                DOMBatchTree t = child.tree;
                child.detachFromTree();
                t.recordRemove(child, formerParent);
            }
        }
    }

    public void removeAllChildren() {
        while (!children.isEmpty()) {
            removeChild(children.get(children.size() - 1));
        }
    }

    public int getChildCount() {
        return children.size();
    }

    public BaseElement getChildAt(int index) {
        return children.get(index);
    }

    public int indexOfChild(BaseElement child) {
        return children.indexOf(child);
    }

    // === Tree attachment ===

    /**
     * Returns the tree this element is attached to, or null if detached.
     */
    public DOMBatchTree getTree() {
        return tree;
    }

    /**
     * Returns true if this element is attached to a tree.
     */
    public boolean isAttached() {
        return tree != null;
    }

    /**
     * Called when this element is added to the tree (directly or via parent).
     * Two passes: first assign IDs to entire subtree, then record creation.
     */
    void attachToTree(DOMBatchTree tree, int indexInParent) {
        assignIds(tree);
        recordAttachment(indexInParent);
    }

    private void assignIds(DOMBatchTree tree) {
        this.tree = tree;
        if (this.id == null) {
            this.id = tree.generateId();
        }
        tree.registerElement(this);

        for (BaseElement child : children) {
            child.assignIds(tree);
        }
    }

    private void recordAttachment(int indexInParent) {
        tree.recordCreate(this, this.parent, indexInParent);

        for (int i = 0; i < children.size(); i++) {
            children.get(i).recordAttachment(i);
        }
    }

    /**
     * Called when this element is removed from the tree.
     * Clears tree reference recursively but does NOT record removal (caller does that).
     */
    void detachFromTree() {
        if (this.tree != null) {
            tree.unregisterElement(this);
            this.tree = null;
        }
        for (BaseElement child : children) {
            child.detachFromTree();
        }
    }

    /**
     * Sets the ID directly. Used by DOMBatchTree for root elements.
     */
    void setId(String id) {
        this.id = id;
    }

    /**
     * Sets the tree reference directly without recording. Used by DOMBatchTree for initial setup.
     */
    void setTreeDirect(DOMBatchTree tree) {
        this.tree = tree;
    }

    @Override
    public String toString() {
        return "<" + tagName + (id != null ? " id=\"" + id + "\"" : "") + ">";
    }
}
