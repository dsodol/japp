package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.IdGenerator;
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
 * Manages a DOM tree and generates JavaScript to synchronize changes to a browser.
 *
 * Users mutate elements directly through method calls. The tree automatically tracks
 * all changes. Call generateUpdateJS() to get JavaScript that applies pending changes,
 * then clears the change log.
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

    public DOMBatchTree(Consumer<String> jsCallback) {
        this.jsCallback = jsCallback;
        this.elementsById = new HashMap<>();
        this.changeLog = new ArrayList<>();
        this.idGenerator = new IdGenerator();

        // Create document structure
        this.root = new BaseElement("html");
        this.head = new BaseElement("head");
        this.body = new BaseElement("body");

        // Set up structure without recording (initial setup)
        root.setId("___internal_id_html");
        root.setTreeDirect(this);
        registerElement(root);

        head.setId("___internal_id_head");
        head.setTreeDirect(this);
        registerElement(head);
        root.getChildren(); // ensure list exists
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

    // === ID generation ===

    public String generateId() {
        return idGenerator.generate();
    }

    /**
     * Initializes ID generator from existing document IDs.
     * Call this when loading an existing document.
     */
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

    // === Change recording ===

    void recordCreate(BaseElement element, BaseElement parent, int childIndex) {
        changeLog.add(DOMChange.create(element, parent, childIndex));
        // if (log.isTraceEnabled()) {
        //     log.trace("Recorded: CREATE {}#{} in {}[{}]", element.getTagName(), element.getId(),
        //             parent != null ? parent.getId() : "null", childIndex);
        // }
    }

    void recordRemove(BaseElement element, BaseElement formerParent) {
        changeLog.add(DOMChange.remove(element, formerParent));
        // if (log.isTraceEnabled()) {
        //     log.trace("Recorded: REMOVE {}#{}", element.getTagName(), element.getId());
        // }
    }

    void recordSetAttribute(BaseElement element, String name, String value) {
        changeLog.add(DOMChange.setAttribute(element, name, value));
        // if (log.isTraceEnabled()) {
        //     log.trace("Recorded: SET_ATTR {}#{}.{}='{}'", element.getTagName(), element.getId(), name, value);
        // }
    }

    void recordRemoveAttribute(BaseElement element, String name) {
        changeLog.add(DOMChange.removeAttribute(element, name));
        // if (log.isTraceEnabled()) {
        //     log.trace("Recorded: REMOVE_ATTR {}#{}.{}", element.getTagName(), element.getId(), name);
        // }
    }

    void recordSetText(BaseElement element, String text) {
        changeLog.add(DOMChange.setText(element, text));
        // if (log.isTraceEnabled()) {
        //     log.trace("Recorded: SET_TEXT {}#{}", element.getTagName(), element.getId());
        // }
    }

    // === Browser-sync notifications (no changeLog, overridden by FormattedDOMTree) ===

    void notifyTextInsert(BaseElement element, int offset, String text) {
        // Base class does nothing - FormattedDOMTree overrides to update line view
    }

    void notifyTextDelete(BaseElement element, int offset, int length) {
        // Base class does nothing - FormattedDOMTree overrides to update line view
    }

    // === JavaScript generation ===

    /**
     * Generates JavaScript to apply all pending changes, then clears the change log.
     * Returns empty string if no changes pending.
     */
    public String generateUpdateJS() {
        if (changeLog.isEmpty()) {
            return "";
        }

        StringBuilder js = new StringBuilder();
        js.append("(function(){\n");

        // Track which elements we've created in this batch (for variable references)
        Map<String, String> createdVars = new HashMap<>();
        int varCounter = 0;

        // Track elements that have been removed (skip subsequent changes to them)
        Set<String> removedIds = new HashSet<>();

        for (DOMChange change : changeLog) {
            String elementId = change.getElement().getId();

            // Skip changes to removed elements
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
        log.debug("Generated {} bytes of update JS", js.length());
        return js.toString();
    }

    /**
     * Generates JS for pending changes and sends to callback.
     * If no changes pending, callback is not called.
     */
    public void flushUpdates() {
        // if (log.isTraceEnabled()) {
        //     log.trace("flushUpdates() called, pending changes: {}", changeLog.size());
        // }
        String js = generateUpdateJS();
        if (!js.isEmpty() && jsCallback != null) {
            // if (log.isTraceEnabled()) {
            //     log.trace("flushUpdates() sending JS to callback:\n{}", js);
            // }
            jsCallback.accept(js);
        }
        // else if (log.isTraceEnabled()) {
        //     log.trace("flushUpdates() no JS to send (empty={}, callback={})", js.isEmpty(), jsCallback != null);
        // }
    }

    private int generateCreateJS(StringBuilder js, DOMChange change, Map<String, String> createdVars, int varCounter) {
        BaseElement element = change.getElement();
        BaseElement parent = change.getParent();
        int childIndex = change.getChildIndex();

        String varName = "e" + (++varCounter);
        createdVars.put(element.getId(), varName);

        // Create element
        js.append("var ").append(varName).append("=document.createElement('")
          .append(element.getTagName()).append("');\n");

        // Set id
        js.append(varName).append(".id='").append(element.getId()).append("';\n");

        // Set attributes
        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            js.append(varName).append(".setAttribute('")
              .append(escapeJS(attr.getKey())).append("','")
              .append(escapeJS(attr.getValue())).append("');\n");
        }

        // Set text content
        StringBuffer textBuf = element.getTextContent();
        if (textBuf.length() > 0) {
            js.append(varName).append(".textContent='").append(escapeJS(textBuf)).append("';\n");
        }

        // Append to parent
        String parentRef = getElementRef(parent, createdVars);
        if (childIndex >= 0 && parent != null && childIndex < parent.getChildCount() - 1) {
            // Insert before a specific sibling (not at end)
            BaseElement nextSibling = parent.getChildAt(childIndex + 1);
            String siblingRef = getElementRef(nextSibling, createdVars);
            js.append(parentRef).append(".insertBefore(").append(varName).append(",")
              .append(siblingRef).append(");\n");
        } else {
            // Append at end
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
          .append(escapeJS(change.getTextContent())).append("';\n");
    }

    private String getElementRef(BaseElement element, Map<String, String> createdVars) {
        if (element == null) {
            return "document.body"; // fallback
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

    // === HTML snapshot generation ===

    /**
     * Generates a complete HTML document string for initial WebView load.
     * Clears pending changes since they are now baked into the HTML.
     */
    public String getSnapshot() {
        // if (log.isTraceEnabled()) {
        //     log.trace("getSnapshot() called, pending changes: {}", changeLog.size());
        // }
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html>\n");
        serializeElement(root, html, 0);
        changeLog.clear();
        // if (log.isTraceEnabled()) {
        //     log.trace("getSnapshot() generated HTML, cleared {} pending changes:\n{}", changeLog.size(), html.toString());
        // }
        return html.toString();
    }

    private void serializeElement(BaseElement element, StringBuilder html, int indent) {
        String tagName = element.getTagName();

        // Opening tag
        html.append("<").append(tagName);

        // ID attribute
        if (element.getId() != null) {
            html.append(" id=\"").append(escapeHTML(element.getId())).append("\"");
        }

        // Other attributes
        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            html.append(" ").append(attr.getKey()).append("=\"")
                .append(escapeHTML(attr.getValue())).append("\"");
        }

        html.append(">");

        // Text content
        StringBuffer textBuf = element.getTextContent();
        if (textBuf.length() > 0) {
            html.append(escapeHTML(textBuf));
        }

        // Children
        List<BaseElement> children = element.getChildren();
        if (!children.isEmpty()) {
            html.append("\n");
            for (BaseElement child : children) {
                serializeElement(child, html, indent + 1);
            }
        }

        // Closing tag
        html.append("</").append(tagName).append(">\n");
    }

    // === Convenience methods ===

    /**
     * Creates a contenteditable editor div in the body.
     */
    public BaseElement createEditor() {
        // if (log.isTraceEnabled()) {
        //     log.trace("createEditor() called");
        // }
        editor = new BaseElement("div");
        editor.setId("___internal_id_editor");
        editor.setAttribute("contenteditable", "true");
        editor.setAttribute("spellcheck", "false");
        body.addChild(editor);
        // if (log.isTraceEnabled()) {
        //     log.trace("createEditor() done, editor id={}", editor.getId());
        // }
        return editor;
    }

    /**
     * Returns the editor element if it exists.
     */
    public BaseElement getEditor() {
        return editor;
    }

    /**
     * Returns true if there are pending changes.
     */
    public boolean hasPendingChanges() {
        return !changeLog.isEmpty();
    }

    /**
     * Returns the number of pending changes.
     */
    public int getPendingChangeCount() {
        return changeLog.size();
    }

    /**
     * Clears pending changes without generating JS.
     */
    public void clearPendingChanges() {
        changeLog.clear();
    }

    // === String escaping ===

    private static String escapeJS(CharSequence s) {
        if (s == null || s.length() == 0) {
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

    private static String escapeHTML(CharSequence s) {
        if (s == null || s.length() == 0) {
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

    /**
     * Adds a child without triggering change recording. Used for initial setup.
     */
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
