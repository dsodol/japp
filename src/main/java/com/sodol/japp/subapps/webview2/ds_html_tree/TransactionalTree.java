package com.sodol.japp.subapps.webview2.ds_html_tree;

import java.util.*;

/**
 * A transactional DOM tree that tracks modifications and generates JavaScript
 * to synchronize changes with an HTML document.
 *
 * Usage:
 * <pre>
 * TransactionalTree tree = new TransactionalTree("div");
 * Transaction txn = tree.beginTransaction();
 * IElement span = txn.getRoot().addChild("span");
 * span.setAttribute("class", "highlight");
 * span.setTextContent("Hello");
 * String js = txn.commit();
 * // Execute js in browser to apply same changes
 * </pre>
 */
public class TransactionalTree {

    // =========================================================================
    // Operation types (sealed interface with records)
    // =========================================================================

    sealed interface Operation permits
            Operation.Add,
            Operation.Remove,
            Operation.SetAttribute,
            Operation.RemoveAttribute,
            Operation.SetTextContent {

        record Add(String parentId, String tagName, String newId) implements Operation {}
        record Remove(String id) implements Operation {}
        record SetAttribute(String id, String name, String value) implements Operation {}
        record RemoveAttribute(String id, String name) implements Operation {}
        record SetTextContent(String id, String text) implements Operation {}
    }

    // =========================================================================
    // Element class (committed tree node)
    // =========================================================================

    class Element implements IElement {
        String id;
        String tagName;
        Map<String, String> attributes = new LinkedHashMap<>();
        String textContent = "";
        Element parent;
        List<Element> children = new ArrayList<>();

        Element(String id, String tagName) {
            this.id = id;
            this.tagName = tagName;
        }

        @Override
        public String getTagName() {
            return tagName;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public void setAttribute(String name, String value) {
            attributes.put(name, value);
        }

        @Override
        public String getAttribute(String name) {
            return attributes.get(name);
        }

        @Override
        public void removeAttribute(String name) {
            attributes.remove(name);
        }

        @Override
        public void setTextContent(String text) {
            this.textContent = text != null ? text : "";
        }

        @Override
        public String getTextContent() {
            return textContent;
        }

        @Override
        public IElement getParent() {
            return parent;
        }

        @Override
        public List<IElement> getChildren() {
            return Collections.unmodifiableList(new ArrayList<>(children));
        }

        @Override
        public IElement getChildById(String id) {
            for (Element child : children) {
                if (child.id.equals(id)) {
                    return child;
                }
            }
            return null;
        }

        @Override
        public IElement addChild(String tagName) {
            Element child = createElement(tagName);
            child.parent = this;
            children.add(child);
            return child;
        }

        @Override
        public void remove() {
            if (parent == null) {
                throw new IllegalStateException("Cannot remove root element");
            }
            parent.children.remove(this);
            removeFromIndex(this);
            parent = null;
        }

        void addChildElement(Element child) {
            child.parent = this;
            children.add(child);
        }

        void removeChildElement(Element child) {
            children.remove(child);
            child.parent = null;
        }
    }

    // =========================================================================
    // Transaction class
    // =========================================================================

    public class Transaction {
        private final List<Operation> operations = new ArrayList<>();

        // Read-your-writes state
        private final Map<String, Element> addedElements = new HashMap<>();
        private final Set<String> removedIds = new HashSet<>();
        private final Map<String, Map<String, String>> pendingAttributes = new HashMap<>();
        private final Set<String> pendingAttributeRemovals = new HashSet<>(); // "id:attrName"
        private final Map<String, String> pendingTextContent = new HashMap<>();

        private boolean committed = false;
        private boolean rolledBack = false;

        /**
         * Gets the root element wrapped in a TransactionElement.
         */
        public TransactionElement getRoot() {
            return new TransactionElement(this, root);
        }

        /**
         * Gets an element by ID, returning null if not found or removed.
         */
        public TransactionElement getElementById(String id) {
            checkActive();

            // Check if removed in this transaction
            if (removedIds.contains(id)) {
                return null;
            }

            // Check if added in this transaction
            Element element = addedElements.get(id);
            if (element != null) {
                return new TransactionElement(this, element);
            }

            // Check committed tree
            element = elementsById.get(id);
            if (element == null) {
                return null;
            }

            return new TransactionElement(this, element);
        }

        /**
         * Commits the transaction, applying changes to the tree.
         * @return JavaScript code that applies the same changes to HTML DOM
         */
        public String commit() {
            checkActive();
            committed = true;

            // Apply operations to committed tree
            applyOperations();

            // Generate JavaScript
            return generateJs();
        }

        /**
         * Rolls back the transaction, discarding all pending changes.
         */
        public void rollback() {
            checkActive();
            rolledBack = true;

            // Clear pending state (elements created but not committed are garbage collected)
            operations.clear();
            addedElements.clear();
            removedIds.clear();
            pendingAttributes.clear();
            pendingAttributeRemovals.clear();
            pendingTextContent.clear();
        }

        /**
         * Returns the number of pending operations.
         */
        public int getOperationCount() {
            return operations.size();
        }

        // ----- Internal methods called by TransactionElement -----

        TransactionElement recordAdd(String parentId, String tagName) {
            checkActive();
            checkNotRemoved(parentId);

            Element newElement = createElement(tagName);
            addedElements.put(newElement.id, newElement);

            // Link to parent (in pending state)
            Element parentElement = findElement(parentId);
            if (parentElement != null) {
                parentElement.addChildElement(newElement);
            }

            operations.add(new Operation.Add(parentId, tagName, newElement.id));
            return new TransactionElement(this, newElement);
        }

        void recordRemove(String id) {
            checkActive();
            if (id.equals(root.id)) {
                throw new IllegalStateException("Cannot remove root element");
            }
            checkNotRemoved(id);

            // Cascade remove to all descendants
            Element element = findElement(id);
            if (element != null) {
                cascadeRemove(element);
            }

            operations.add(new Operation.Remove(id));
        }

        void recordSetAttribute(String id, String name, String value) {
            checkActive();
            checkNotRemoved(id);

            pendingAttributes.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(name, value);
            pendingAttributeRemovals.remove(id + ":" + name);

            operations.add(new Operation.SetAttribute(id, name, value));
        }

        void recordRemoveAttribute(String id, String name) {
            checkActive();
            checkNotRemoved(id);

            Map<String, String> attrs = pendingAttributes.get(id);
            if (attrs != null) {
                attrs.remove(name);
            }
            pendingAttributeRemovals.add(id + ":" + name);

            operations.add(new Operation.RemoveAttribute(id, name));
        }

        void recordSetTextContent(String id, String text) {
            checkActive();
            checkNotRemoved(id);

            pendingTextContent.put(id, text);

            operations.add(new Operation.SetTextContent(id, text));
        }

        String getPendingAttribute(String id, String name) {
            // Check if removed
            if (pendingAttributeRemovals.contains(id + ":" + name)) {
                return null;
            }
            // Check pending
            Map<String, String> attrs = pendingAttributes.get(id);
            if (attrs != null && attrs.containsKey(name)) {
                return attrs.get(name);
            }
            return null;
        }

        boolean hasPendingAttribute(String id, String name) {
            if (pendingAttributeRemovals.contains(id + ":" + name)) {
                return true; // "has" in sense of "was modified" (to null)
            }
            Map<String, String> attrs = pendingAttributes.get(id);
            return attrs != null && attrs.containsKey(name);
        }

        boolean isAttributePendingRemoval(String id, String name) {
            return pendingAttributeRemovals.contains(id + ":" + name);
        }

        String getPendingTextContent(String id) {
            return pendingTextContent.get(id);
        }

        boolean hasPendingTextContent(String id) {
            return pendingTextContent.containsKey(id);
        }

        boolean isRemoved(String id) {
            return removedIds.contains(id);
        }

        // ----- Private helpers -----

        private void checkActive() {
            if (committed) {
                throw new IllegalStateException("Transaction already committed");
            }
            if (rolledBack) {
                throw new IllegalStateException("Transaction already rolled back");
            }
        }

        private void checkNotRemoved(String id) {
            if (removedIds.contains(id)) {
                throw new IllegalStateException("Element " + id + " has been removed in this transaction");
            }
        }

        private Element findElement(String id) {
            Element e = addedElements.get(id);
            if (e != null) return e;
            return elementsById.get(id);
        }

        private void cascadeRemove(Element element) {
            removedIds.add(element.id);
            for (Element child : new ArrayList<>(element.children)) {
                cascadeRemove(child);
            }
        }

        private void applyOperations() {
            for (Operation op : operations) {
                switch (op) {
                    case Operation.Add(var parentId, var tagName, var newId) -> {
                        // Element already created and linked during recordAdd
                        // Just ensure it's in the main index
                        Element newEl = addedElements.get(newId);
                        if (newEl != null) {
                            elementsById.put(newId, newEl);
                        }
                    }
                    case Operation.Remove(var id) -> {
                        Element el = elementsById.get(id);
                        if (el != null && el.parent != null) {
                            el.parent.removeChildElement(el);
                            removeFromIndex(el);
                        }
                    }
                    case Operation.SetAttribute(var id, var name, var value) -> {
                        Element el = elementsById.get(id);
                        if (el != null) {
                            el.setAttribute(name, value);
                        }
                    }
                    case Operation.RemoveAttribute(var id, var name) -> {
                        Element el = elementsById.get(id);
                        if (el != null) {
                            el.removeAttribute(name);
                        }
                    }
                    case Operation.SetTextContent(var id, var text) -> {
                        Element el = elementsById.get(id);
                        if (el != null) {
                            el.setTextContent(text);
                        }
                    }
                }
            }
        }

        private String generateJs() {
            if (operations.isEmpty()) {
                return "";
            }

            StringBuilder js = new StringBuilder();
            js.append("// Transaction: ").append(operations.size()).append(" operations\n");

            for (Operation op : operations) {
                switch (op) {
                    case Operation.Add(var parentId, var tagName, var newId) -> {
                        js.append("(function() {\n");
                        js.append("  var el = document.createElement('").append(escapeJs(tagName)).append("');\n");
                        js.append("  el.id = '").append(escapeJs(newId)).append("';\n");
                        js.append("  document.getElementById('").append(escapeJs(parentId)).append("').appendChild(el);\n");
                        js.append("})();\n");
                    }
                    case Operation.Remove(var id) -> {
                        js.append("document.getElementById('").append(escapeJs(id)).append("').remove();\n");
                    }
                    case Operation.SetAttribute(var id, var name, var value) -> {
                        js.append("document.getElementById('").append(escapeJs(id)).append("').setAttribute('");
                        js.append(escapeJs(name)).append("', '").append(escapeJs(value)).append("');\n");
                    }
                    case Operation.RemoveAttribute(var id, var name) -> {
                        js.append("document.getElementById('").append(escapeJs(id)).append("').removeAttribute('");
                        js.append(escapeJs(name)).append("');\n");
                    }
                    case Operation.SetTextContent(var id, var text) -> {
                        js.append("document.getElementById('").append(escapeJs(id)).append("').textContent = '");
                        js.append(escapeJs(text)).append("';\n");
                    }
                }
            }
            return js.toString();
        }
    }

    // =========================================================================
    // TransactionElement class (view layer)
    // =========================================================================

    public class TransactionElement implements IElement {
        private final Transaction txn;
        private final Element base;

        TransactionElement(Transaction txn, Element base) {
            this.txn = txn;
            this.base = base;
        }

        @Override
        public String getTagName() {
            return base.tagName;
        }

        @Override
        public String getId() {
            return base.id;
        }

        @Override
        public void setAttribute(String name, String value) {
            txn.recordSetAttribute(base.id, name, value);
        }

        @Override
        public String getAttribute(String name) {
            // Check pending first (read-your-writes)
            if (txn.isAttributePendingRemoval(base.id, name)) {
                return null;
            }
            if (txn.hasPendingAttribute(base.id, name)) {
                return txn.getPendingAttribute(base.id, name);
            }
            // Fall back to committed
            return base.getAttribute(name);
        }

        @Override
        public void removeAttribute(String name) {
            txn.recordRemoveAttribute(base.id, name);
        }

        @Override
        public void setTextContent(String text) {
            txn.recordSetTextContent(base.id, text);
        }

        @Override
        public String getTextContent() {
            // Check pending first (read-your-writes)
            if (txn.hasPendingTextContent(base.id)) {
                return txn.getPendingTextContent(base.id);
            }
            return base.getTextContent();
        }

        @Override
        public IElement getParent() {
            if (base.parent == null) {
                return null;
            }
            if (txn.isRemoved(base.parent.id)) {
                return null;
            }
            return new TransactionElement(txn, base.parent);
        }

        @Override
        public List<IElement> getChildren() {
            List<IElement> result = new ArrayList<>();
            for (Element child : base.children) {
                if (!txn.isRemoved(child.id)) {
                    result.add(new TransactionElement(txn, child));
                }
            }
            return Collections.unmodifiableList(result);
        }

        @Override
        public IElement getChildById(String id) {
            if (txn.isRemoved(id)) {
                return null;
            }
            for (Element child : base.children) {
                if (child.id.equals(id)) {
                    return new TransactionElement(txn, child);
                }
            }
            return null;
        }

        @Override
        public IElement addChild(String tagName) {
            return txn.recordAdd(base.id, tagName);
        }

        @Override
        public void remove() {
            txn.recordRemove(base.id);
        }

        /**
         * Returns the underlying element ID (for testing/debugging).
         */
        public String getBaseId() {
            return base.id;
        }
    }

    // =========================================================================
    // TransactionalTree fields and methods
    // =========================================================================

    private Element root;
    private int nextId = 1;
    private final Map<String, Element> elementsById = new HashMap<>();

    /**
     * Creates a new transactional tree with the given root tag name.
     * @param rootTagName the HTML tag name for the root element (e.g., "div")
     */
    public TransactionalTree(String rootTagName) {
        root = createElement(rootTagName);
    }

    /**
     * Begins a new transaction.
     * @return a new Transaction for making changes
     */
    public Transaction beginTransaction() {
        return new Transaction();
    }

    /**
     * Gets the root element ID (for use in JavaScript initialization).
     */
    public String getRootId() {
        return root.id;
    }

    /**
     * Gets the root tag name.
     */
    public String getRootTagName() {
        return root.tagName;
    }

    /**
     * Gets a committed element by ID (outside of transaction, for testing).
     * @return the element, or null if not found
     */
    public IElement getCommittedElement(String id) {
        return elementsById.get(id);
    }

    /**
     * Gets the total number of elements in the committed tree.
     */
    public int getElementCount() {
        return elementsById.size();
    }

    // ----- Private helpers -----

    private Element createElement(String tagName) {
        String id = "ds-" + (nextId++);
        Element el = new Element(id, tagName);
        elementsById.put(id, el);
        return el;
    }

    private void removeFromIndex(Element element) {
        elementsById.remove(element.id);
        for (Element child : new ArrayList<>(element.children)) {
            removeFromIndex(child);
        }
    }

    /**
     * Escapes a string for use in a JavaScript single-quoted string literal.
     */
    private static String escapeJs(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\'' -> sb.append("\\'");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
