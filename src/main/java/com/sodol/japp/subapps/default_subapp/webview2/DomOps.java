package com.sodol.japp.subapps.default_subapp.webview2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Java wrapper for DOM operations via WebView2.
 *
 * <p>Provides a type-safe API for manipulating the DOM in WebView2.
 * Operations are executed via the dom_ops.js library loaded in the browser.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * DomOps dom = new DomOps(webview::executeScript);
 *
 * // Fire-and-forget mutations
 * dom.setText("#title", "Hello World");
 * dom.addClass("#editor", "active");
 *
 * // Async queries
 * dom.getText("#editor").thenAccept(text -> {
 *     System.out.println("Content: " + text);
 * });
 *
 * // Batched operations
 * dom.batch()
 *    .setText("#title", "New Title")
 *    .addClass("#editor", "modified")
 *    .execute();
 * </pre>
 */
public class DomOps {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @FunctionalInterface
    public interface ScriptExecutor {
        void execute(String script, Consumer<String> onResult);
    }

    private final ScriptExecutor executor;

    public DomOps(ScriptExecutor executor) {
        this.executor = executor;
    }

    // ══════════════════════════════════════════════════════════════
    // QUERIES (async, return CompletableFuture)
    // ══════════════════════════════════════════════════════════════

    public CompletableFuture<String> getText(String selector) {
        return query("getText", selector);
    }

    public CompletableFuture<String> getHtml(String selector) {
        return query("getHtml", selector);
    }

    public CompletableFuture<String> getAttr(String selector, String attr) {
        return query("getAttr", selector, attr);
    }

    public CompletableFuture<Boolean> hasClass(String selector, String cls) {
        return query("hasClass", selector, cls).thenApply("true"::equals);
    }

    public CompletableFuture<String> getSelection() {
        return query("getSelection");
    }

    // ══════════════════════════════════════════════════════════════
    // MUTATIONS (fire-and-forget)
    // ══════════════════════════════════════════════════════════════

    public void setText(String selector, String text) {
        exec("setText", selector, text);
    }

    public void setHtml(String selector, String html) {
        exec("setHtml", selector, html);
    }

    public void setAttr(String selector, String attr, String value) {
        exec("setAttr", selector, attr, value);
    }

    public void removeAttr(String selector, String attr) {
        exec("removeAttr", selector, attr);
    }

    public void addClass(String selector, String cls) {
        exec("addClass", selector, cls);
    }

    public void removeClass(String selector, String cls) {
        exec("removeClass", selector, cls);
    }

    public void toggleClass(String selector, String cls) {
        exec("toggleClass", selector, cls);
    }

    public void setStyle(String selector, String prop, String value) {
        exec("setStyle", selector, prop, value);
    }

    public void focus(String selector) {
        exec("focus", selector);
    }

    public void blur(String selector) {
        exec("blur", selector);
    }

    // ══════════════════════════════════════════════════════════════
    // STRUCTURE
    // ══════════════════════════════════════════════════════════════

    public void remove(String selector) {
        exec("remove", selector);
    }

    public void clear(String selector) {
        exec("clear", selector);
    }

    // ══════════════════════════════════════════════════════════════
    // RICH TEXT (for editor)
    // ══════════════════════════════════════════════════════════════

    public void execCommand(String command) {
        exec("execCommand", command);
    }

    public void execCommand(String command, String value) {
        exec("execCommand", command, value);
    }

    public void bold() {
        execCommand("bold");
    }

    public void italic() {
        execCommand("italic");
    }

    public void underline() {
        execCommand("underline");
    }

    public void strikeThrough() {
        execCommand("strikeThrough");
    }

    public void undo() {
        execCommand("undo");
    }

    public void redo() {
        execCommand("redo");
    }

    public void insertHtml(String html) {
        exec("insertAtCursor", html);
    }

    public void insertText(String text) {
        exec("insertTextAtCursor", text);
    }

    public void formatBlock(String tag) {
        execCommand("formatBlock", tag);
    }

    public void removeFormat() {
        execCommand("removeFormat");
    }

    public void insertOrderedList() {
        execCommand("insertOrderedList");
    }

    public void insertUnorderedList() {
        execCommand("insertUnorderedList");
    }

    // ══════════════════════════════════════════════════════════════
    // BATCHING
    // ══════════════════════════════════════════════════════════════

    public BatchBuilder batch() {
        return new BatchBuilder(this);
    }

    void executeBatch(List<Op> ops) {
        if (ops.isEmpty()) return;

        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < ops.size(); i++) {
            if (i > 0) json.append(",");
            Op op = ops.get(i);
            json.append("{\"fn\":\"").append(op.fn).append("\",\"args\":[");
            json.append(toJsonArgs(op.args));
            json.append("]}");
        }
        json.append("]");

        String script = "domOps.batch(" + json + ")";
        log.trace("executeBatch: {}", script);
        executor.execute(script, null);
    }

    // ══════════════════════════════════════════════════════════════
    // INTERNAL
    // ══════════════════════════════════════════════════════════════

    private void exec(String fn, Object... args) {
        String script = "domOps." + fn + "(" + toJsonArgs(args) + ")";
        log.trace("exec: {}", script);
        executor.execute(script, null);
    }

    private CompletableFuture<String> query(String fn, Object... args) {
        CompletableFuture<String> future = new CompletableFuture<>();
        String script = "domOps." + fn + "(" + toJsonArgs(args) + ")";
        log.trace("query: {}", script);
        executor.execute(script, result -> {
            // Result is JSON-encoded, strip quotes if string
            String value = result;
            if (value != null && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
                // Unescape basic sequences
                value = value.replace("\\\"", "\"")
                             .replace("\\n", "\n")
                             .replace("\\r", "\r")
                             .replace("\\t", "\t")
                             .replace("\\\\", "\\");
            }
            future.complete(value);
        });
        return future;
    }

    private String toJsonArgs(Object... args) {
        return Arrays.stream(args)
                .map(this::toJsonValue)
                .collect(Collectors.joining(", "));
    }

    private String toJsonValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) return "\"" + escapeJson(s) + "\"";
        if (value instanceof Number) return value.toString();
        if (value instanceof Boolean) return value.toString();
        return "\"" + escapeJson(value.toString()) + "\"";
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // ══════════════════════════════════════════════════════════════
    // BATCH BUILDER
    // ══════════════════════════════════════════════════════════════

    public static class BatchBuilder {
        private final DomOps dom;
        private final List<Op> ops = new ArrayList<>();

        BatchBuilder(DomOps dom) {
            this.dom = dom;
        }

        public BatchBuilder setText(String sel, String text) {
            ops.add(new Op("setText", sel, text));
            return this;
        }

        public BatchBuilder setHtml(String sel, String html) {
            ops.add(new Op("setHtml", sel, html));
            return this;
        }

        public BatchBuilder setAttr(String sel, String attr, String value) {
            ops.add(new Op("setAttr", sel, attr, value));
            return this;
        }

        public BatchBuilder addClass(String sel, String cls) {
            ops.add(new Op("addClass", sel, cls));
            return this;
        }

        public BatchBuilder removeClass(String sel, String cls) {
            ops.add(new Op("removeClass", sel, cls));
            return this;
        }

        public BatchBuilder toggleClass(String sel, String cls) {
            ops.add(new Op("toggleClass", sel, cls));
            return this;
        }

        public BatchBuilder setStyle(String sel, String prop, String value) {
            ops.add(new Op("setStyle", sel, prop, value));
            return this;
        }

        public BatchBuilder execCommand(String cmd) {
            ops.add(new Op("execCommand", cmd));
            return this;
        }

        public BatchBuilder execCommand(String cmd, String value) {
            ops.add(new Op("execCommand", cmd, value));
            return this;
        }

        public BatchBuilder focus(String sel) {
            ops.add(new Op("focus", sel));
            return this;
        }

        public void execute() {
            dom.executeBatch(ops);
        }
    }

    record Op(String fn, Object... args) {}
}
