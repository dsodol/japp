package com.sodol.japp.subapps.default_subapp.webview2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controller for the WebView2-based editor.
 *
 * <p>Handles messages from JavaScript (toolbar clicks, shortcuts, content changes)
 * and executes the appropriate DOM operations via DomOps.</p>
 *
 * <h2>Message Flow</h2>
 * <pre>
 * User clicks Bold button
 *   → JS: domEvents.send('toolbarClick', {button: 'bold'})
 *   → Java: handleMessage() → handleToolbarClick('bold')
 *   → Java: dom.bold()
 *   → JS: domOps.execCommand('bold')
 *   → DOM is updated
 * </pre>
 */
public class EditorController {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final DomOps dom;

    // Editor state (lives in Java!)
    private boolean isBold = false;
    private boolean isItalic = false;
    private boolean isUnderline = false;
    private boolean isStrikeThrough = false;
    private int charCount = 0;
    private int wordCount = 0;

    public EditorController(DomOps.ScriptExecutor executor) {
        this.dom = new DomOps(executor);
    }

    /**
     * Handle a message from JavaScript.
     * This should be called from the WebView2Control message listener.
     */
    public void handleMessage(String messageJson) {
        try {
            Map<String, String> msg = parseSimpleJson(messageJson);
            String type = msg.get("type");
            if (type == null) {
                log.warn("handleMessage: no type in message: {}", messageJson);
                return;
            }

            switch (type) {
                case "editorReady" -> handleEditorReady();
                case "toolbarClick" -> handleToolbarClick(msg.get("button"));
                case "shortcut" -> handleShortcut(msg.get("action"));
                case "formatState" -> handleFormatState(msg);
                case "contentChanged" -> handleContentChanged(msg);
                case "selectionchange" -> handleSelectionChange(msg);
                case "editorFocus" -> handleEditorFocus();
                case "editorBlur" -> handleEditorBlur();
                default -> log.trace("handleMessage: unhandled type={}", type);
            }
        } catch (Exception e) {
            log.error("handleMessage: failed to parse: {}", messageJson, e);
        }
    }

    private void handleEditorReady() {
        log.info("Editor ready");
        updateStatus("Ready");
    }

    private void handleToolbarClick(String button) {
        log.debug("Toolbar click: {}", button);
        executeFormatCommand(button);
    }

    private void handleShortcut(String action) {
        log.debug("Shortcut: {}", action);
        executeFormatCommand(action);
    }

    private void executeFormatCommand(String command) {
        switch (command) {
            case "bold" -> dom.bold();
            case "italic" -> dom.italic();
            case "underline" -> dom.underline();
            case "strikethrough" -> dom.strikeThrough();
            case "undo" -> dom.undo();
            case "redo" -> dom.redo();
            case "heading" -> dom.formatBlock("h1");
            case "quote" -> dom.formatBlock("blockquote");
            case "code" -> dom.formatBlock("pre");
            case "ul" -> dom.insertUnorderedList();
            case "ol" -> dom.insertOrderedList();
            case "clear" -> dom.removeFormat();
            default -> log.warn("Unknown format command: {}", command);
        }
    }

    private void handleFormatState(Map<String, String> msg) {
        isBold = getBool(msg, "bold");
        isItalic = getBool(msg, "italic");
        isUnderline = getBool(msg, "underline");
        isStrikeThrough = getBool(msg, "strikeThrough");
        log.trace("Format state: bold={}, italic={}, underline={}", isBold, isItalic, isUnderline);
    }

    private void handleContentChanged(Map<String, String> msg) {
        charCount = getInt(msg, "chars");
        wordCount = getInt(msg, "words");
        log.trace("Content changed: chars={}, words={}", charCount, wordCount);
    }

    private void handleSelectionChange(Map<String, String> msg) {
        // Selection info is in msg.selection if needed
        log.trace("Selection changed");
    }

    private void handleEditorFocus() {
        log.trace("Editor focused");
    }

    private void handleEditorBlur() {
        log.trace("Editor blurred");
    }

    private void updateStatus(String text) {
        dom.setText("#status-message", text);
    }

    // ══════════════════════════════════════════════════════════════
    // PUBLIC API
    // ══════════════════════════════════════════════════════════════

    public DomOps getDom() {
        return dom;
    }

    public void setContent(String html) {
        dom.setHtml("#editor", html);
    }

    public void getContent(Consumer<String> callback) {
        dom.getHtml("#editor").thenAccept(callback);
    }

    public void insertTextAtCursor(String text) {
        dom.insertText(text);
    }

    public void insertHtmlAtCursor(String html) {
        dom.insertHtml(html);
    }

    public void applyBold() {
        dom.bold();
    }

    public void applyItalic() {
        dom.italic();
    }

    public void applyUnderline() {
        dom.underline();
    }

    public int getCharCount() {
        return charCount;
    }

    public int getWordCount() {
        return wordCount;
    }

    public boolean isBold() {
        return isBold;
    }

    public boolean isItalic() {
        return isItalic;
    }

    public boolean isUnderline() {
        return isUnderline;
    }

    // ══════════════════════════════════════════════════════════════
    // HELPERS
    // ══════════════════════════════════════════════════════════════

    private static final Pattern JSON_FIELD = Pattern.compile("\"(\\w+)\"\\s*:\\s*(\"[^\"]*\"|\\d+|true|false|null)");

    /**
     * Simple JSON parser for flat objects with string/number/boolean values.
     * Not a full JSON parser - just enough for our message protocol.
     */
    private static Map<String, String> parseSimpleJson(String json) {
        Map<String, String> result = new HashMap<>();
        Matcher m = JSON_FIELD.matcher(json);
        while (m.find()) {
            String key = m.group(1);
            String value = m.group(2);
            // Strip quotes from string values
            if (value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
            }
            result.put(key, value);
        }
        return result;
    }

    private static boolean getBool(Map<String, String> map, String key) {
        String val = map.get(key);
        return "true".equals(val);
    }

    private static int getInt(Map<String, String> map, String key) {
        String val = map.get(key);
        if (val == null) return 0;
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
