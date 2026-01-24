package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Generic element tree with change tracking and JS sync.
 *
 * The tree is content-agnostic — it knows nothing about HTML structure.
 * Clients populate it with whatever elements they need.
 *
 * Change log is for JS browser sync only.
 */
public class DOMBatchTree {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private BaseElement root;
    private final Map<String, BaseElement> elementsById;
    private final List<DOMChange> changeLog;
    private final IdGenerator idGenerator;
    private final Consumer<String> jsCallback;
    private final boolean autoGenerateIds;
    private Runnable onContentChanged;

    // Pending caret position (set during input handling, cleared on flush)
    private String pendingCaretElementId;
    private int pendingCaretOffset = -1;

    // Java-controlled mode: Java handles all DOM updates, browser never modifies DOM
    private boolean javaControlledMode = false;

    public DOMBatchTree(Consumer<String> jsCallback) {
        this(jsCallback, true);
    }

    public DOMBatchTree(Consumer<String> jsCallback, boolean autoGenerateIds) {
        this.jsCallback = jsCallback;
        this.autoGenerateIds = autoGenerateIds;
        this.elementsById = new HashMap<>();
        this.changeLog = new ArrayList<>();
        this.idGenerator = new IdGenerator();
        // Tree starts empty — client sets root
    }

    // === Core accessors ===

    public BaseElement getRoot() {
        return root;
    }

    /**
     * Sets the root element and attaches it (and all descendants) to this tree.
     */
    public void setRoot(BaseElement root) {
        this.root = root;
        if (root != null) {
            root.setTreeDirect(this);
            attachSubtree(root);
        }
    }

    private void attachSubtree(BaseElement element) {
        // Generate ID if auto-generation is enabled and element has none
        if (element.getId() == null && autoGenerateIds) {
            element.setIdDirect(generateId());
        }
        if (element.getId() != null) {
            registerElement(element);
        }
        for (BaseElement child : element.getChildren()) {
            child.setTreeDirect(this);
            attachSubtree(child);
        }
    }

    public BaseElement getElementById(String id) {
        return elementsById.get(id);
    }

    public Collection<BaseElement> getAllElements() {
        return elementsById.values();
    }

    /**
     * Total line count for entire document.
     */
    public int getTotalLineCount() {
        return root != null ? root.getSubtreeLineCount() : 0;
    }

    // === Content change notification ===

    public void setOnContentChanged(Runnable callback) {
        this.onContentChanged = callback;
    }

    void notifyContentChanged(BaseElement element) {
        if (onContentChanged != null) {
            onContentChanged.run();
        }
    }

    // === ID generation ===

    public boolean isAutoGenerateIds() {
        return autoGenerateIds;
    }

    public String generateId() {
        return idGenerator.generate();
    }

    public void initializeIdsFromDocument(Collection<String> existingIds) {
        idGenerator.initializeFromDocument(existingIds);
    }

    // === Element registration ===

    void registerElement(BaseElement element) {
        if (element.getId() != null) {
            elementsById.put(element.getId(), element);
        }
    }

    void unregisterElement(BaseElement element) {
        if (element.getId() != null) {
            elementsById.remove(element.getId());
        }
    }

    void unregisterElement(String id) {
        if (id != null) {
            elementsById.remove(id);
        }
    }

    // === Change recording (for JS sync) ===

    void recordCreate(BaseElement element, BaseElement parent, int childIndex) {
        changeLog.add(DOMChange.create(element, parent, childIndex));
        notifyContentChanged(element);
    }

    void recordRemove(BaseElement element, BaseElement formerParent) {
        changeLog.add(DOMChange.remove(element, formerParent));
        notifyContentChanged(element);
    }

    void recordSetAttribute(BaseElement element, String name, String value) {
        changeLog.add(DOMChange.setAttribute(element, name, value));
        notifyContentChanged(element);
    }

    void recordRemoveAttribute(BaseElement element, String name) {
        changeLog.add(DOMChange.removeAttribute(element, name));
        notifyContentChanged(element);
    }

    void recordSetText(BaseElement element) {
        changeLog.add(DOMChange.setText(element));
        notifyContentChanged(element);
    }

    public void recordSetCaret(String elementId, int offset) {
        this.pendingCaretElementId = elementId;
        this.pendingCaretOffset = offset;
    }

    public void recordSetCaret(BaseElement element, int offset) {
        recordSetCaret(element.getId(), offset);
    }

    public void recordInsertText(BaseElement element, int offset, String text) {
        changeLog.add(DOMChange.insertText(element, offset, text));
        notifyContentChanged(element);
    }

    public void recordDeleteText(BaseElement element, int offset, int count) {
        changeLog.add(DOMChange.deleteText(element, offset, count));
        notifyContentChanged(element);
    }

    // === Java-controlled mode ===

    public void setJavaControlledMode(boolean enabled) {
        this.javaControlledMode = enabled;
    }

    public boolean isJavaControlledMode() {
        return javaControlledMode;
    }

    // === JavaScript generation ===

    public String generateUpdateJS() {
        if (changeLog.isEmpty() && pendingCaretElementId == null) {
            return "";
        }

        StringBuilder js = new StringBuilder();
        js.append("(function(){\n");

        Map<String, String> createdVars = new HashMap<>();
        int varCounter = 0;
        Set<String> removedIds = new HashSet<>();

        for (DOMChange change : changeLog) {
            String elementId = change.getElement().getId();

            if (removedIds.contains(elementId)) {
                continue;
            }

            switch (change.getType()) {
                case CREATE:
                    varCounter = generateCreateJS(js, change, createdVars, varCounter);
                    break;
                case REMOVE:
                    js.append("__remove('").append(elementId).append("');\n");
                    collectRemovedIds(change.getElement(), removedIds);
                    break;
                case SET_ATTRIBUTE:
                    js.append("__setAttr('").append(elementId).append("','")
                      .append(escapeJS(change.getAttributeName())).append("','")
                      .append(escapeJS(change.getAttributeValue())).append("');\n");
                    break;
                case REMOVE_ATTRIBUTE:
                    js.append("__removeAttr('").append(elementId).append("','")
                      .append(escapeJS(change.getAttributeName())).append("');\n");
                    break;
                case SET_TEXT:
                    js.append("__setText('").append(elementId).append("','")
                      .append(escapeJS(change.getElement().getTextContent())).append("');\n");
                    break;
                case INSERT_TEXT:
                    js.append("__insertText('").append(elementId).append("',")
                      .append(change.getTextOffset()).append(",'")
                      .append(escapeJS(change.getInsertedText())).append("');\n");
                    break;
                case DELETE_TEXT:
                    js.append("__deleteText('").append(elementId).append("',")
                      .append(change.getTextOffset()).append(",")
                      .append(change.getDeleteCount()).append(");\n");
                    break;
            }
        }

        // Caret movement (after DOM updates)
        if (pendingCaretElementId != null && pendingCaretOffset >= 0) {
            js.append("__setCaret('").append(pendingCaretElementId)
              .append("',").append(pendingCaretOffset).append(");\n");
            pendingCaretElementId = null;
            pendingCaretOffset = -1;
        }

        js.append("})();");
        changeLog.clear();
        return js.toString();
    }

    public void flushUpdates() {
        String js = generateUpdateJS();
        if (!js.isEmpty() && jsCallback != null) {
            jsCallback.accept(js);
        }
    }

    private int generateCreateJS(StringBuilder js, DOMChange change, Map<String, String> createdVars, int varCounter) {
        BaseElement element = change.getElement();
        BaseElement parent = change.getParent();
        int childIndex = change.getChildIndex();

        String varName = "e" + (++varCounter);
        createdVars.put(element.getId(), varName);

        if (element.isTextNode()) {
            // TextNode: use createTextNode instead of createElement
            String textContent = element.getTextContent();
            js.append("var ").append(varName).append("=document.createTextNode('")
              .append(escapeJS(textContent)).append("');\n");
        } else {
            // Regular element
            js.append("var ").append(varName).append("=document.createElement('")
              .append(element.getTagName()).append("');\n");

            for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
                js.append(varName).append(".setAttribute('")
                  .append(escapeJS(attr.getKey())).append("','")
                  .append(escapeJS(attr.getValue())).append("');\n");
            }

            String textContent = element.getTextContent();
            if (!textContent.isEmpty()) {
                js.append(varName).append(".textContent='").append(escapeJS(textContent)).append("';\n");
            }
        }

        String parentRef = getElementRef(parent, createdVars);
        if (childIndex >= 0 && parent != null && childIndex < parent.getChildCount() - 1) {
            BaseElement nextSibling = parent.getChildAt(childIndex + 1);
            String siblingRef = getElementRef(nextSibling, createdVars);
            js.append(parentRef).append(".insertBefore(").append(varName).append(",")
              .append(siblingRef).append(");\n");
        } else {
            js.append(parentRef).append(".appendChild(").append(varName).append(");\n");
        }

        return varCounter;
    }

    private void generateRemoveJS(StringBuilder js, DOMChange change, Map<String, String> createdVars) {
        String ref = getElementRef(change.getElement(), createdVars);
        js.append(ref).append(".remove();\n");
    }

    private void generateSetAttributeJS(StringBuilder js, DOMChange change, Map<String, String> createdVars) {
        String ref = getElementRef(change.getElement(), createdVars);
        js.append(ref).append(".setAttribute('")
          .append(escapeJS(change.getAttributeName())).append("','")
          .append(escapeJS(change.getAttributeValue())).append("');\n");
    }

    private void generateRemoveAttributeJS(StringBuilder js, DOMChange change, Map<String, String> createdVars) {
        String ref = getElementRef(change.getElement(), createdVars);
        js.append(ref).append(".removeAttribute('")
          .append(escapeJS(change.getAttributeName())).append("');\n");
    }

    private void generateSetTextJS(StringBuilder js, DOMChange change, Map<String, String> createdVars) {
        String ref = getElementRef(change.getElement(), createdVars);
        js.append(ref).append(".textContent='")
          .append(escapeJS(change.getElement().getTextContent())).append("';\n");
    }

    private String getElementRef(BaseElement element, Map<String, String> createdVars) {
        if (element == null) {
            return "document.body";
        }
        String varName = createdVars.get(element.getId());
        if (varName != null) {
            return varName;
        }
        return "document.getElementById('" + element.getId() + "')";
    }

    private void collectRemovedIds(BaseElement element, Set<String> removedIds) {
        removedIds.add(element.getId());
        for (BaseElement child : element.getChildren()) {
            collectRemovedIds(child, removedIds);
        }
    }

    // === HTML generation ===

    /**
     * Generate HTML from tree. Pure function, no side effects.
     * @param pretty true for indented/readable output, false for compact
     */
    public String toHtml(boolean pretty) {
        if (root == null) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html>\n");
        serializeElement(root, html, pretty, 0);
        return html.toString();
    }

    /**
     * Generate compact HTML and clear change log. For browser sync.
     */
    public String getSnapshot() {
        String html = toHtml(false);
        changeLog.clear();
        return html;
    }

    private void serializeElement(BaseElement element, StringBuilder html, boolean pretty, int indent) {
        String indentStr = pretty ? "  ".repeat(indent) : "";
        String newline = pretty ? "\n" : "";

        // TextNode: output text only, no tags
        if (element.isTextNode()) {
            String textContent = element.getTextContent();
            if (!textContent.isEmpty()) {
                if (pretty) {
                    html.append(indentStr);
                }
                html.append(escapeHTML(textContent));
                html.append(newline);
            }
            return;
        }

        String tagName = element.getTagName();

        // Open tag
        html.append(indentStr).append("<").append(tagName);

        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            html.append(" ").append(attr.getKey()).append("=\"")
                .append(escapeHTML(attr.getValue())).append("\"");
        }

        html.append(">");

        // Text content (for elements that have both text and children, text comes first)
        String textContent = element.getTextContent();
        if (!textContent.isEmpty()) {
            html.append(escapeHTML(textContent));
        }

        // Children
        List<BaseElement> children = element.getChildren();
        if (!children.isEmpty()) {
            html.append(newline);
            for (BaseElement child : children) {
                serializeElement(child, html, pretty, indent + 1);
            }
            html.append(indentStr);
        }

        // Close tag
        html.append("</").append(tagName).append(">").append(newline);
    }

    // === Change log status ===

    public boolean hasPendingChanges() {
        return !changeLog.isEmpty();
    }

    public int getPendingChangeCount() {
        return changeLog.size();
    }

    public void clearPendingChanges() {
        changeLog.clear();
    }

    // === Escaping ===

    private static String escapeJS(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '\'': sb.append("\\'"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String escapeHTML(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

}
