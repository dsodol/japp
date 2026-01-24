package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DOM element with O(1) line count architecture.
 *
 * Content is stored as List<StringBuffer> where each entry is one line.
 * Line count = contentLines.size() (structural, no cache).
 */
public class BaseElement {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String tagName;
    private final Map<String, String> attributes;
    private final List<StringBuffer> contentLines;
    private final List<BaseElement> children;
    private BaseElement parent;
    private DOMBatchTree tree;

    public BaseElement(String tagName) {
        this.tagName = tagName;
        this.attributes = new LinkedHashMap<>();
        this.contentLines = new ArrayList<>();
        this.children = new ArrayList<>();
    }

    // === Line count (structural) ===

    /**
     * Lines for this element only: open tag + content + close tag.
     */
    public int getOwnLineCount() {
        return 2 + contentLines.size();
    }

    /**
     * Total lines for this element and all descendants.
     * Computed by traversal, no cache.
     */
    public int getSubtreeLineCount() {
        int total = getOwnLineCount();
        for (BaseElement child : children) {
            total += child.getSubtreeLineCount();
        }
        return total;
    }

    // === Accessors ===

    public String getId() {
        return attributes.get("id");
    }

    public String getTagName() {
        return tagName;
    }

    public boolean isTextNode() {
        return TextNode.TAG_NAME.equals(tagName);
    }

    public Map<String, String> getAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    public List<StringBuffer> getContentLines() {
        return Collections.unmodifiableList(contentLines);
    }

    public List<BaseElement> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public BaseElement getParent() {
        return parent;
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

    // === Attribute mutation ===

    public void setAttribute(String name, String value) {
        if (name == null) {
            throw new IllegalArgumentException("Attribute name cannot be null");
        }
        if (value == null) {
            removeAttribute(name);
            return;
        }
        String oldValue = attributes.put(name, value);
        if (!value.equals(oldValue)) {
            // Update index when id changes
            if ("id".equals(name) && tree != null) {
                if (oldValue != null) {
                    tree.unregisterElement(oldValue);
                }
                tree.registerElement(this);
            }
            if (tree != null) {
                tree.recordSetAttribute(this, name, value);
            }
        }
    }

    public void removeAttribute(String name) {
        if (name == null) {
            return;
        }
        String oldValue = attributes.remove(name);
        if (oldValue != null) {
            // Update index when id is removed
            if ("id".equals(name) && tree != null) {
                tree.unregisterElement(oldValue);
            }
            if (tree != null) {
                tree.recordRemoveAttribute(this, name);
            }
        }
    }

    public String getAttribute(String name) {
        return attributes.get(name);
    }

    public boolean hasAttribute(String name) {
        return attributes.containsKey(name);
    }

    // === Content mutation ===

    /**
     * Sets text content, replacing all existing content lines.
     * Splits by newline into separate StringBuffers.
     */
    public void setTextContent(String text) {
        contentLines.clear();
        if (text != null && !text.isEmpty()) {
            String[] lines = text.split("\n", -1);
            for (String line : lines) {
                contentLines.add(new StringBuffer(line));
            }
        }
        if (tree != null) {
            tree.recordSetText(this);
        }
    }

    /**
     * Returns full text content as a single string (lines joined by newline).
     */
    public String getTextContent() {
        if (contentLines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < contentLines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(contentLines.get(i));
        }
        return sb.toString();
    }

    /**
     * Get a specific content line.
     */
    public StringBuffer getContentLine(int lineIndex) {
        return contentLines.get(lineIndex);
    }

    /**
     * Insert a new content line at the specified index.
     */
    public void insertContentLine(int lineIndex, String text) {
        contentLines.add(lineIndex, new StringBuffer(text != null ? text : ""));
        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    /**
     * Remove a content line at the specified index.
     */
    public void removeContentLine(int lineIndex) {
        contentLines.remove(lineIndex);
        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    /**
     * Insert text into a specific line at the given offset.
     */
    public void insertTextInLine(int lineIndex, int offset, String text) {
        contentLines.get(lineIndex).insert(offset, text);
        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    /**
     * Delete text from a specific line.
     */
    public void deleteTextInLine(int lineIndex, int offset, int length) {
        StringBuffer line = contentLines.get(lineIndex);
        line.delete(offset, offset + length);
        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    // === Input handling ===

    /**
     * Called when browser proposes input with collapsed selection (caret).
     * Subclasses override to handle input and return operations.
     * @return InputResult with operations, or block/allow
     */
    public InputResult handleInput(String inputType, String data, int offset) {
        return InputResult.block();
    }

    /**
     * Called when browser proposes input with range selection.
     * For same-element selections, anchorOffset and focusOffset define the range.
     * For cross-element selections, focusElementId differs from this element's ID.
     * @return InputResult with operations, or block/allow
     */
    public InputResult handleInputWithSelection(String inputType, String data,
            int anchorOffset, String focusElementId, int focusOffset) {
        return InputResult.block();
    }

    /**
     * Browser-sync insert: updates model without recording to changeLog.
     * Called when browser proposes insert and Java approves.
     */
    public void syncInsertText(int offset, String text) {
        // Insert into the flat text representation, then rebuild contentLines
        String current = getTextContent();
        String newText = current.substring(0, offset) + text + current.substring(offset);

        contentLines.clear();
        if (!newText.isEmpty()) {
            String[] lines = newText.split("\n", -1);
            for (String line : lines) {
                contentLines.add(new StringBuffer(line));
            }
        }

        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    /**
     * Browser-sync delete: updates model without recording to changeLog.
     * Called when browser proposes delete and Java approves.
     */
    public void syncDeleteText(int offset, int length) {
        String current = getTextContent();
        String newText = current.substring(0, offset) + current.substring(offset + length);

        contentLines.clear();
        if (!newText.isEmpty()) {
            String[] lines = newText.split("\n", -1);
            for (String line : lines) {
                contentLines.add(new StringBuffer(line));
            }
        }

        if (tree != null) {
            tree.notifyContentChanged(this);
        }
    }

    // === Caret targeting ===

    /**
     * Returns true if this element can accept the caret directly.
     * Override in TextSpan to return true.
     */
    public boolean isCaretTarget() {
        return false;
    }

    /**
     * Returns the element that should receive the caret.
     * Default: find first descendant that is a caret target, else delegate to parent.
     * TextSpan overrides to return itself.
     */
    public BaseElement getCaretTarget() {
        BaseElement found = findFirstCaretTargetDescendant();
        if (found != null) {
            return found;
        }
        if (parent != null) {
            return parent.getCaretTarget();
        }
        return null;
    }

    private BaseElement findFirstCaretTargetDescendant() {
        for (BaseElement child : children) {
            if (child.isCaretTarget()) {
                return child;
            }
            BaseElement found = child.findFirstCaretTargetDescendant();
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // === Child mutation ===

    public void addChild(BaseElement child) {
        insertChildAt(children.size(), child);
    }

    public void insertChildAt(int index, BaseElement child) {
        if (child == null) {
            throw new IllegalArgumentException("Child cannot be null");
        }
        if (child.parent != null) {
            child.parent.removeChild(child);
        }

        child.parent = this;
        children.add(index, child);

        if (tree != null) {
            child.attachToTree(tree, index);
        }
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

    // === Tree attachment ===

    public DOMBatchTree getTree() {
        return tree;
    }

    public boolean isAttached() {
        return tree != null;
    }

    void attachToTree(DOMBatchTree tree, int indexInParent) {
        assignIds(tree);
        recordAttachment(indexInParent);
    }

    private void assignIds(DOMBatchTree tree) {
        this.tree = tree;
        if (getId() == null && tree.isAutoGenerateIds()) {
            // Use attributes.put directly to avoid recording a change during attachment
            attributes.put("id", tree.generateId());
        }
        if (getId() != null) {
            tree.registerElement(this);
        }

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

    void detachFromTree() {
        if (this.tree != null) {
            tree.unregisterElement(this);
            this.tree = null;
        }
        for (BaseElement child : children) {
            child.detachFromTree();
        }
    }

    public void setId(String id) {
        setAttribute("id", id);
    }

    /**
     * Sets ID directly without recording a change. For use during attachment.
     */
    void setIdDirect(String id) {
        attributes.put("id", id);
    }

    void setTreeDirect(DOMBatchTree tree) {
        this.tree = tree;
    }

    @Override
    public String toString() {
        String id = getId();
        return "<" + tagName + (id != null ? " id=\"" + id + "\"" : "") + ">";
    }
}
