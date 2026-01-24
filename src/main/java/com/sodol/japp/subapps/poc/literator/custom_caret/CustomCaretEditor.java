package com.sodol.japp.subapps.poc.literator.custom_caret;

import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Editor component with custom caret.
 *
 * Key difference from LiteratorEditor:
 * - NO contenteditable
 * - Java owns all state (caret position, text content)
 * - Browser just renders and translates coordinates
 * - Custom caret is a positioned div with CSS blink animation
 */
public class CustomCaretEditor extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final DS_WebView2_NativeMouse webView;
    private CustomCaretHostObject host;

    // Caret state - Java owns this
    private String caretElementId = "s1";
    private int caretOffset = 0;

    // Content state - Java owns this too
    private String textContent = "Hello world";

    private boolean webViewReady = false;

    public CustomCaretEditor(Composite parent, int style) {
        super(parent, style);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        webView = new DS_WebView2_NativeMouse(this, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("CustomCaretEditor created");
    }

    // === Public API ===

    public DS_WebView2 getWebView() {
        return webView;
    }

    public String getCaretElementId() {
        return caretElementId;
    }

    public int getCaretOffset() {
        return caretOffset;
    }

    /**
     * Insert text at current caret position.
     */
    public void insertTextAtCaret(String text) {
        if (!webViewReady) {
            log.warn("insertTextAtCaret: webView not ready");
            return;
        }

        // Update Java state
        textContent = textContent.substring(0, caretOffset) + text + textContent.substring(caretOffset);
        caretOffset += text.length();

        // Update browser
        String escapedText = escapeJs(textContent);
        String js = String.format(
            "__setText('%s', '%s'); __positionCaret('%s', %d);",
            caretElementId, escapedText, caretElementId, caretOffset
        );
        webView.executeScript(js, null);

        log.debug("Inserted '{}' at offset {}, new content length={}", text, caretOffset - text.length(), textContent.length());
    }

    // === Internal ===

    private void onWebViewReady() {
        log.info("WebView ready");
        webViewReady = true;

        // Native keyboard handling - handle ALL keys here, block ALL from browser
        webView.setAcceleratorKeyFilter(this::handleNativeKey);

        // Native mouse handling - clicks intercepted at window subclass level
        webView.setMouseHandler(this::handleNativeClick);

        // Host object for JS logging only (click/keydown handlers removed)
        setupHost();
        navigateToInitialContent();
    }

    /**
     * Native keyboard handler. Receives ALL keys at native level before browser sees them.
     * Handles the key, then returns false to block it from reaching browser JS.
     */
    private boolean handleNativeKey(int vk, boolean ctrl, boolean shift, boolean alt) {
        // VK codes: https://docs.microsoft.com/en-us/windows/win32/inputdev/virtual-key-codes
        // VK_LEFT=0x25, VK_UP=0x26, VK_RIGHT=0x27, VK_DOWN=0x28
        // VK_HOME=0x24, VK_END=0x23
        // VK_BACK=0x08, VK_DELETE=0x2E
        // VK_RETURN=0x0D, VK_TAB=0x09

        log.trace("handleNativeKey: vk=0x{}, ctrl={}, shift={}, alt={}", Integer.toHexString(vk), ctrl, shift, alt);

        // Arrow keys
        if (vk == 0x25) { // Left
            if (caretOffset > 0) {
                caretOffset--;
                positionCaret();
            }
            return false;
        }
        if (vk == 0x27) { // Right
            if (caretOffset < textContent.length()) {
                caretOffset++;
                positionCaret();
            }
            return false;
        }

        // Home
        if (vk == 0x24) {
            caretOffset = 0;
            positionCaret();
            return false;
        }

        // End
        if (vk == 0x23) {
            caretOffset = textContent.length();
            positionCaret();
            return false;
        }

        // Backspace
        if (vk == 0x08) {
            if (caretOffset > 0) {
                textContent = textContent.substring(0, caretOffset - 1) + textContent.substring(caretOffset);
                caretOffset--;
                updateContent();
            }
            return false;
        }

        // Delete
        if (vk == 0x2E) {
            if (caretOffset < textContent.length()) {
                textContent = textContent.substring(0, caretOffset) + textContent.substring(caretOffset + 1);
                updateContent();
            }
            return false;
        }

        // Space
        if (vk == 0x20) {
            insertTextAtCaret(" ");
            return false;
        }

        // Letters A-Z (VK 0x41-0x5A)
        if (vk >= 0x41 && vk <= 0x5A && !ctrl && !alt) {
            char c = (char) vk;
            if (!shift) {
                c = Character.toLowerCase(c);
            }
            insertTextAtCaret(String.valueOf(c));
            return false;
        }

        // Digits 0-9 (VK 0x30-0x39)
        if (vk >= 0x30 && vk <= 0x39 && !ctrl && !alt) {
            if (shift) {
                // Shifted digits -> symbols (US keyboard layout)
                char[] symbols = {')', '!', '@', '#', '$', '%', '^', '&', '*', '('};
                insertTextAtCaret(String.valueOf(symbols[vk - 0x30]));
            } else {
                insertTextAtCaret(String.valueOf((char) vk));
            }
            return false;
        }

        // Common punctuation (US keyboard)
        if (!ctrl && !alt) {
            String ch = mapPunctuation(vk, shift);
            if (ch != null) {
                insertTextAtCaret(ch);
                return false;
            }
        }

        log.trace("handleNativeKey: unhandled vk=0x{}", Integer.toHexString(vk));
        return false;  // Block ALL keys from browser
    }

    /**
     * Map punctuation virtual keys to characters (US keyboard layout).
     */
    private String mapPunctuation(int vk, boolean shift) {
        return switch (vk) {
            case 0xBA -> shift ? ":" : ";";   // VK_OEM_1 (;:)
            case 0xBB -> shift ? "+" : "=";   // VK_OEM_PLUS
            case 0xBC -> shift ? "<" : ",";   // VK_OEM_COMMA
            case 0xBD -> shift ? "_" : "-";   // VK_OEM_MINUS
            case 0xBE -> shift ? ">" : ".";   // VK_OEM_PERIOD
            case 0xBF -> shift ? "?" : "/";   // VK_OEM_2 (/?)
            case 0xC0 -> shift ? "~" : "`";   // VK_OEM_3 (`~)
            case 0xDB -> shift ? "{" : "[";   // VK_OEM_4 ([{)
            case 0xDC -> shift ? "|" : "\\";  // VK_OEM_5 (\|)
            case 0xDD -> shift ? "}" : "]";   // VK_OEM_6 (]})
            case 0xDE -> shift ? "\"" : "'";  // VK_OEM_7 ('")
            default -> null;
        };
    }

    private void setupHost() {
        host = new CustomCaretHostObject();
        // No click or keyboard handlers - all input handled natively
        webView.addHostObjectToScript("editor", host);
        log.info("Host object 'editor' registered (for JS logging only)");
    }

    private void navigateToInitialContent() {
        String html = buildHtml();
        webView.navigateToString(html);
        log.debug("Navigated to initial content");
    }

    private String buildHtml() {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <style>
                    * {
                        user-select: none;
                    }
                    body {
                        font-family: sans-serif;
                        padding: 20px;
                        margin: 0;
                    }
                    #content {
                        position: relative;
                    }
                    #caret {
                        position: absolute;
                        width: 2px;
                        height: 1.2em;
                        background: black;
                        animation: blink 1s step-end infinite;
                        pointer-events: none;
                    }
                    @keyframes blink {
                        50%% { opacity: 0; }
                    }
                    p {
                        margin: 0.5em 0;
                    }
                    span {
                        white-space: pre-wrap;
                    }
                </style>
            </head>
            <body>
                <div id="content">
                    <p id="p1"><span id="s1">%s</span></p>
                </div>
                <div id="caret"></div>

                <script>
                // === Logging ===
                function jlog(level, msg) {
                    chrome.webview.hostObjects.sync.editor.log(level, msg);
                }

                // === Error handling ===
                window.onerror = function(message, source, lineno, colno, error) {
                    jlog("ERROR", "JS ERROR: " + message + " at " + source + ":" + lineno);
                    return false;
                };

                // === DOM helpers ===
                function __setText(elementId, text) {
                    document.getElementById(elementId).textContent = text;
                }

                function __positionCaret(elementId, offset) {
                    const el = document.getElementById(elementId);
                    const textNode = el.firstChild;
                    if (!textNode) {
                        jlog("WARN", "__positionCaret: no text node in " + elementId);
                        return;
                    }

                    const range = document.createRange();
                    range.setStart(textNode, Math.min(offset, textNode.length));
                    range.collapse(true);

                    const rect = range.getBoundingClientRect();
                    const caret = document.getElementById('caret');

                    // Get the element's computed line-height for caret height
                    const computedStyle = window.getComputedStyle(el);
                    const lineHeight = parseFloat(computedStyle.lineHeight) || parseFloat(computedStyle.fontSize) * 1.2;

                    caret.style.left = rect.left + 'px';
                    caret.style.top = rect.top + 'px';
                    caret.style.height = lineHeight + 'px';

                    jlog("TRACE", "__positionCaret: " + elementId + "@" + offset + " -> (" + rect.left + ", " + rect.top + ")");
                }

                function __getCaretPosition(x, y) {
                    // Use caretRangeFromPoint to find text position at coordinates
                    const range = document.caretRangeFromPoint(x, y);
                    if (!range) {
                        return JSON.stringify({ id: null, offset: 0 });
                    }

                    // Find the parent element with an id
                    let node = range.startContainer;
                    if (node.nodeType === 3) { // Text node
                        node = node.parentElement;
                    }

                    // Walk up to find element with id
                    while (node && !node.id) {
                        node = node.parentElement;
                    }

                    return JSON.stringify({
                        id: node ? node.id : null,
                        offset: range.startOffset
                    });
                }

                // === NO Event handlers ===
                // Mouse handled natively by Java via window subclassing
                // Keyboard handled natively by Java via AcceleratorKeyFilter

                // Initial caret position
                setTimeout(function() {
                    __positionCaret('s1', 0);
                }, 100);
                </script>
            </body>
            </html>
            """.formatted(escapeHtml(textContent));
    }

    // === Native Event Handlers ===

    /**
     * Native mouse click handler. Called from window subclass, not from JS.
     */
    private void handleNativeClick(int x, int y) {
        log.trace("handleNativeClick: ({}, {})", x, y);

        // Ask browser to translate coordinates to text position
        String js = "__getCaretPosition(" + x + ", " + y + ")";
        webView.executeScript(js, new CaretPositionCallback());
    }

    private class CaretPositionCallback implements java.util.function.Consumer<String> {
        @Override
        public void accept(String result) {
            getDisplay().asyncExec(new CaretPositionRunnable(result));
        }
    }

    private class CaretPositionRunnable implements Runnable {
        private final String result;

        CaretPositionRunnable(String result) {
            this.result = result;
        }

        @Override
        public void run() {
            handleCaretPositionResult(result);
        }
    }

    private void handleCaretPositionResult(String result) {
        if (result == null) return;

        try {
            // Parse JSON result: {"id": "s1", "offset": 5}
            String json = result;
            if (json.startsWith("\"")) {
                // Unescape if wrapped in quotes
                json = json.substring(1, json.length() - 1).replace("\\\"", "\"");
            }

            int idStart = json.indexOf("\"id\":");
            int offsetStart = json.indexOf("\"offset\":");

            if (idStart < 0 || offsetStart < 0) {
                log.warn("handleCaretPositionResult: cannot parse {}", result);
                return;
            }

            // Extract id value
            int idValueStart = json.indexOf("\"", idStart + 5) + 1;
            int idValueEnd = json.indexOf("\"", idValueStart);
            String id = idValueEnd > idValueStart ? json.substring(idValueStart, idValueEnd) : null;

            // Extract offset value
            int offsetValueStart = offsetStart + 9;
            int offsetValueEnd = offsetValueStart;
            while (offsetValueEnd < json.length() &&
                   (Character.isDigit(json.charAt(offsetValueEnd)) || json.charAt(offsetValueEnd) == '-')) {
                offsetValueEnd++;
            }
            int offset = Integer.parseInt(json.substring(offsetValueStart, offsetValueEnd).trim());

            if (id != null && !id.equals("null")) {
                caretElementId = id;
                caretOffset = Math.min(offset, textContent.length());

                // Position caret in browser
                String js = String.format("__positionCaret('%s', %d)", caretElementId, caretOffset);
                webView.executeScript(js, null);

                log.debug("Click positioned caret: {}@{}", caretElementId, caretOffset);
            }
        } catch (Exception e) {
            log.warn("handleCaretPositionResult: error parsing {}", result, e);
        }
    }

    private void positionCaret() {
        if (!webViewReady) return;
        String js = String.format("__positionCaret('%s', %d)", caretElementId, caretOffset);
        webView.executeScript(js, null);
    }

    private void updateContent() {
        if (!webViewReady) return;
        String escapedText = escapeJs(textContent);
        String js = String.format(
            "__setText('%s', '%s'); __positionCaret('%s', %d);",
            caretElementId, escapedText, caretElementId, caretOffset
        );
        webView.executeScript(js, null);
    }

    // === Escaping ===

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String escapeJs(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
