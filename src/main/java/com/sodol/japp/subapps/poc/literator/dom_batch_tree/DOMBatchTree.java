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
 * DOM tree with O(1) insertion architecture.
 *
 * No global line list. No line ranges. Line counts derived from structure.
 * Change log is for JS browser sync only.
 */
public class DOMBatchTree {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final BaseElement root;
    private final BaseElement head;
    private final BaseElement body;
    private BaseElement editor;
    private final Map<String, BaseElement> elementsById;
    private final List<DOMChange> changeLog;
    private final IdGenerator idGenerator;
    private final Consumer<String> jsCallback;
    private Runnable onContentChanged;

    public DOMBatchTree(Consumer<String> jsCallback) {
        this.jsCallback = jsCallback;
        this.elementsById = new HashMap<>();
        this.changeLog = new ArrayList<>();
        this.idGenerator = new IdGenerator();

        // Create document structure without recording
        this.root = new BaseElement("html");
        this.head = new BaseElement("head");
        this.body = new BaseElement("body");

        root.setId("___internal_id_html");
        root.setTreeDirect(this);
        registerElement(root);

        head.setId("___internal_id_head");
        head.setTreeDirect(this);
        registerElement(head);
        addChildDirect(root, head);

        body.setId("___internal_id_body");
        body.setTreeDirect(this);
        registerElement(body);
        addChildDirect(root, body);
    }

    // === Core accessors ===

    public BaseElement getRoot() {
        return root;
    }

    public BaseElement getHead() {
        return head;
    }

    public BaseElement getBody() {
        return body;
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
        return root.getSubtreeLineCount();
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

    // === JavaScript generation ===

    public String generateUpdateJS() {
        if (changeLog.isEmpty()) {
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
                    generateRemoveJS(js, change, createdVars);
                    collectRemovedIds(change.getElement(), removedIds);
                    break;
                case SET_ATTRIBUTE:
                    generateSetAttributeJS(js, change, createdVars);
                    break;
                case REMOVE_ATTRIBUTE:
                    generateRemoveAttributeJS(js, change, createdVars);
                    break;
                case SET_TEXT:
                    generateSetTextJS(js, change, createdVars);
                    break;
            }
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

        js.append("var ").append(varName).append("=document.createElement('")
          .append(element.getTagName()).append("');\n");

        js.append(varName).append(".id='").append(element.getId()).append("';\n");

        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            js.append(varName).append(".setAttribute('")
              .append(escapeJS(attr.getKey())).append("','")
              .append(escapeJS(attr.getValue())).append("');\n");
        }

        String textContent = element.getTextContent();
        if (!textContent.isEmpty()) {
            js.append(varName).append(".textContent='").append(escapeJS(textContent)).append("';\n");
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

    // === HTML snapshot ===

    public String getSnapshot() {
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html>\n");
        serializeElement(root, html);
        changeLog.clear();
        return html.toString();
    }

    private void serializeElement(BaseElement element, StringBuilder html) {
        String tagName = element.getTagName();

        html.append("<").append(tagName);

        if (element.getId() != null) {
            html.append(" id=\"").append(escapeHTML(element.getId())).append("\"");
        }

        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            html.append(" ").append(attr.getKey()).append("=\"")
                .append(escapeHTML(attr.getValue())).append("\"");
        }

        html.append(">");

        String textContent = element.getTextContent();
        if (!textContent.isEmpty()) {
            html.append(escapeHTML(textContent));
        }

        List<BaseElement> children = element.getChildren();
        if (!children.isEmpty()) {
            html.append("\n");
            for (BaseElement child : children) {
                serializeElement(child, html);
            }
        }

        html.append("</").append(tagName).append(">\n");
    }

    // === Convenience ===

    public BaseElement createEditor() {
        editor = new BaseElement("div");
        editor.setId("___internal_id_editor");
        editor.setAttribute("contenteditable", "true");
        editor.setAttribute("spellcheck", "false");
        body.addChild(editor);
        return editor;
    }

    public BaseElement getEditor() {
        return editor;
    }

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

    // === Private helpers ===

    private void addChildDirect(BaseElement parent, BaseElement child) {
        try {
            java.lang.reflect.Field childrenField = BaseElement.class.getDeclaredField("children");
            childrenField.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<BaseElement> children = (List<BaseElement>) childrenField.get(parent);
            children.add(child);

            java.lang.reflect.Field parentField = BaseElement.class.getDeclaredField("parent");
            parentField.setAccessible(true);
            parentField.set(child, parent);
        } catch (Exception e) {
            throw new RuntimeException("Failed to add child directly", e);
        }
    }
}
