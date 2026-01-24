package com.sodol.japp.subapps.poc.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMOp;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.InputResult;
import com.sodol.japp.webview2.DS_HostObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * Host object for Literator editor, exposed to JavaScript as "caretTracker".
 *
 * Handles all JS → Java communication:
 * - log(level, message) — internal logging, not exposed as handler
 * - handleInput(...) — input interception, returns boolean
 * - onSelectionChange(...) — selection change notification
 *
 * Usage:
 *   LiteratorHostObject host = new LiteratorHostObject();
 *   host.setOnHandleInput(this::onHandleInput);
 *   host.setOnSelectionChange(this::onSelectionChange);
 *   webView.addHostObjectToScript("caretTracker", host);
 */
public class LiteratorHostObject extends DS_HostObject {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private HandleInputHandler onHandleInput;
    private SelectionChangeHandler onSelectionChange;

    public LiteratorHostObject() {
        super("caretTracker");
        addMethod("log", this::bridgeLog);
        addMethod("handleInput", this::bridgeHandleInput);
        addMethod("onSelectionChange", this::bridgeSelectionChange);
    }

    // === Typed setters ===

    public void setOnHandleInput(HandleInputHandler handler) {
        this.onHandleInput = handler;
    }

    public void setOnSelectionChange(SelectionChangeHandler handler) {
        this.onSelectionChange = handler;
    }

    // === Bridges ===

    /**
     * JS → Java: Logging bridge (internal).
     *
     * Arguments:
     *   args[0]: String level - "ERROR", "WARN", "INFO", "DEBUG", "TRACE"
     *   args[1]: String message
     *
     * JS source:
     * <pre>{@code
     * const jlog = chrome.webview.hostObjects.sync.caretTracker.log;
     * jlog(LOG_ERROR, "JS ERROR: " + message);
     * }</pre>
     */
    private Object bridgeLog(Object[] args) {
        HostArgs a = new HostArgs(args);
        String level = a.str(0, "TRACE");
        String msg = a.str(1, "");
        switch (level.toUpperCase()) {
            case "ERROR" -> log.error("[JS] {}", msg);
            case "WARN" -> log.warn("[JS] {}", msg);
            case "INFO" -> log.info("[JS] {}", msg);
            case "DEBUG" -> log.debug("[JS] {}", msg);
            default -> log.trace("[JS] {}", msg);
        }
        return null;
    }

    /**
     * JS → Java: Input interception.
     *
     * Arguments:
     *   args[0]: String inputType - "insertText", "deleteContentBackward", etc.
     *   args[1]: String data - inserted text (for insertText), empty otherwise
     *   args[2]: int anchorNodeType - 1 (Element) or 3 (Text)
     *   args[3]: String anchorParentId - parent element's id
     *   args[4]: String anchorSelfId - anchor element's id (null if text node)
     *   args[5]: int anchorOffset - offset in anchor node
     *   args[6]: int focusNodeType - 1 (Element) or 3 (Text)
     *   args[7]: String focusParentId - parent element's id
     *   args[8]: String focusSelfId - focus element's id (null if text node)
     *   args[9]: int focusOffset - offset in focus node
     *
     * Returns:
     *   - true: allow browser default
     *   - false: block, no ops
     *   - JSON string: block + execute these ops synchronously
     */
    private Object bridgeHandleInput(Object[] args) {
        if (onHandleInput == null) {
            return false;
        }

        InputResult result = onHandleInput.handle(HandleInputArgs.parse(args));

        if (result.allowBrowser()) {
            return true;
        }

        List<DOMOp> ops = result.ops();
        if (ops.isEmpty()) {
            return false;
        }

        return serializeOps(ops);
    }

    // === Serialization ===

    private String serializeOps(List<DOMOp> ops) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < ops.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeOp(ops.get(i)));
        }
        sb.append("]");
        return sb.toString();
    }

    private String serializeOp(DOMOp op) {
        return switch (op) {
            case DOMOp.InsertText t ->
                "{\"op\":\"insertText\",\"id\":\"%s\",\"offset\":%d,\"text\":\"%s\"}"
                    .formatted(t.elementId(), t.offset(), escapeJson(t.text()));
            case DOMOp.DeleteText t ->
                "{\"op\":\"deleteText\",\"id\":\"%s\",\"offset\":%d,\"count\":%d}"
                    .formatted(t.elementId(), t.offset(), t.count());
            case DOMOp.SetText t ->
                "{\"op\":\"setText\",\"id\":\"%s\",\"text\":\"%s\"}"
                    .formatted(t.elementId(), escapeJson(t.text()));
            case DOMOp.SetCaret t ->
                "{\"op\":\"setCaret\",\"id\":\"%s\",\"offset\":%d}"
                    .formatted(t.elementId(), t.offset());
        };
    }

    private String escapeJson(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * JS → Java: Selection change notification.
     *
     * Arguments:
     *   args[0]: int anchorNodeType - 1 (Element) or 3 (Text)
     *   args[1]: String anchorParentId - parent element's id
     *   args[2]: String anchorSelfId - anchor element's id (null if text node)
     *   args[3]: int anchorOffset - offset in anchor node
     *   args[4]: int focusNodeType - 1 (Element) or 3 (Text)
     *   args[5]: String focusParentId - parent element's id
     *   args[6]: String focusSelfId - focus element's id (null if text node)
     *   args[7]: int focusOffset - offset in focus node
     */
    private Object bridgeSelectionChange(Object[] args) {
        if (onSelectionChange == null) {
            return null;
        }
        onSelectionChange.handle(SelectionChangeArgs.parse(args));
        return null;
    }

    // === Handler interfaces ===

    @FunctionalInterface
    public interface HandleInputHandler {
        InputResult handle(HandleInputArgs args);
    }

    @FunctionalInterface
    public interface SelectionChangeHandler {
        void handle(SelectionChangeArgs args);
    }

    // === Enums ===

    /**
     * DOM node type as reported by JavaScript's Node.nodeType.
     */
    public enum NodeType {
        ELEMENT(1),
        TEXT(3),
        UNKNOWN(0);

        private final int value;

        NodeType(int value) {
            this.value = value;
        }

        public int value() {
            return value;
        }

        public static NodeType fromValue(int value) {
            return switch (value) {
                case 1 -> ELEMENT;
                case 3 -> TEXT;
                default -> UNKNOWN;
            };
        }
    }

    // === Args records ===

    /**
     * Selection point: one end of a selection (anchor or focus).
     *
     * @param nodeType ELEMENT or TEXT (from JS Node.nodeType)
     * @param parentId parent element's id (always available)
     * @param selfId   element's own id (null for text nodes)
     * @param offset   offset within the node (character position for text, child index for element)
     */
    public record SelectionPoint(NodeType nodeType, String parentId, String selfId, int offset) {

        /** Returns true if this is a text node. */
        public boolean isTextNode() {
            return nodeType == NodeType.TEXT;
        }

        /** Returns the element id to use for lookup: parentId for text nodes, selfId for elements. */
        public String elementId() {
            return isTextNode() ? parentId : selfId;
        }
    }

    /**
     * Arguments for handleInput call.
     */
    public record HandleInputArgs(
            String inputType,
            String data,
            SelectionPoint anchor,
            SelectionPoint focus
    ) {
        static HandleInputArgs parse(Object[] args) {
            HostArgs a = new HostArgs(args);
            return new HandleInputArgs(
                    a.str(0, ""),
                    a.str(1, ""),
                    new SelectionPoint(NodeType.fromValue(a.num(2)), a.str(3), a.str(4), a.num(5)),
                    new SelectionPoint(NodeType.fromValue(a.num(6)), a.str(7), a.str(8), a.num(9))
            );
        }

        /** Returns true if anchor and focus are the same (collapsed selection / caret). */
        public boolean isCollapsed() {
            return anchor.elementId() != null
                    && anchor.elementId().equals(focus.elementId())
                    && anchor.offset() == focus.offset();
        }
    }

    /**
     * Arguments for onSelectionChange call.
     */
    public record SelectionChangeArgs(
            SelectionPoint anchor,
            SelectionPoint focus
    ) {
        static SelectionChangeArgs parse(Object[] args) {
            HostArgs a = new HostArgs(args);
            return new SelectionChangeArgs(
                    new SelectionPoint(NodeType.fromValue(a.num(0)), a.str(1), a.str(2), a.num(3)),
                    new SelectionPoint(NodeType.fromValue(a.num(4)), a.str(5), a.str(6), a.num(7))
            );
        }
    }

    // === Helper class for parsing Object[] ===

    /**
     * Helper for extracting typed values from Object[] args.
     */
    public static class HostArgs {
        private final Object[] args;

        public HostArgs(Object[] args) {
            this.args = args;
        }

        /** Get string at index, or null if missing/null. */
        public String str(int index) {
            return args.length > index && args[index] != null ? args[index].toString() : null;
        }

        /** Get string at index, or default if missing/null. */
        public String str(int index, String defaultValue) {
            String s = str(index);
            return s != null ? s : defaultValue;
        }

        /** Get int at index, or 0 if missing/not a number. */
        public int num(int index) {
            return args.length > index && args[index] instanceof Number n ? n.intValue() : 0;
        }
    }
}
