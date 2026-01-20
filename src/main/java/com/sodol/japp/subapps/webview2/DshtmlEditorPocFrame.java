package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.webview2.literator.LiteratorDocument;
import com.sodol.japp.subapps.webview2.literator.LiteratorEditorHost;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.invoke.MethodHandles;

/**
 * Literator POC Frame - Proof of concept for Java-controlled document editing.
 *
 * Architecture:
 * - ALL editing logic lives in Java (LiteratorDocument, LiteratorEditorHost)
 * - JavaScript is a thin layer: captures events, calls Java, executes DOM commands
 * - Communication via WebView2 Host Objects (synchronous JS -> Java calls)
 */
public class DshtmlEditorPocFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DS_WebView2 webView;
    private Arena arena;
    private LiteratorDocument document;
    private LiteratorEditorHost editorHost;
    private Label statusLabel;

    public DshtmlEditorPocFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Literator POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Toolbar
        ToolBar toolbar = new ToolBar(this, SWT.BORDER);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        ToolItem boldBtn = new ToolItem(toolbar, SWT.PUSH);
        boldBtn.setText("Bold");
        boldBtn.addListener(SWT.Selection, e -> applyFormat("b"));

        ToolItem italicBtn = new ToolItem(toolbar, SWT.PUSH);
        italicBtn.setText("Italic");
        italicBtn.addListener(SWT.Selection, e -> applyFormat("i"));

        new ToolItem(toolbar, SWT.SEPARATOR);

        ToolItem dumpBtn = new ToolItem(toolbar, SWT.PUSH);
        dumpBtn.setText("Dump Model");
        dumpBtn.addListener(SWT.Selection, e -> dumpModel());

        ToolItem latencyBtn = new ToolItem(toolbar, SWT.PUSH);
        latencyBtn.setText("Check Latency");
        latencyBtn.addListener(SWT.Selection, e -> checkLatency());

        // Status bar
        statusLabel = new Label(this, SWT.BORDER);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        statusLabel.setText("Initializing...");

        // Container for DS_WebView2
        Composite container = new Composite(this, SWT.NONE);
        GridLayout containerLayout = new GridLayout(1, false);
        containerLayout.marginWidth = 5;
        containerLayout.marginHeight = 5;
        container.setLayout(containerLayout);
        container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // DS_WebView2 control
        webView = new DS_WebView2(container, SWT.BORDER);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("DshtmlEditorPocFrame created");

        // Initialize document model
        document = new LiteratorDocument();

        // Initialize on UI thread after frame is shown
        getDisplay().asyncExec(this::initializeWebView);
    }

    private void initializeWebView() {
        log.info("Initializing WebView2...");
        statusLabel.setText("Initializing WebView2...");

        webView.initialize(() -> {
            log.info("WebView2 initialized, registering host object...");
            getDisplay().asyncExec(this::registerHostAndLoad);
        });
    }

    private void registerHostAndLoad() {
        // Create arena for host object lifetime
        arena = Arena.ofShared();

        // Create editor host with document model
        editorHost = new LiteratorEditorHost(arena, document);

        // Register host object with WebView2
        webView.addHostObjectToScript("editor", editorHost.getHostObject());
        log.info("Host object 'editor' registered");

        // Load the editor HTML
        String html = generateEditorHtml();
        webView.navigateToString(html);

        statusLabel.setText("Ready - Type to test latency");
        log.info("Literator POC ready");
    }

    private void dumpModel() {
        log.info("\n{}", document.dump());
        statusLabel.setText("Model dumped to log");
    }

    private void checkLatency() {
        webView.executeScript("window.lastLatencyMs || 'N/A'", result -> {
            getDisplay().asyncExec(() -> {
                statusLabel.setText("Last latency: " + result + " ms");
            });
        });
    }

    /**
     * Applies bold or italic formatting via toolbar button.
     * Executes JavaScript that gets selection and calls handleKeyDown.
     */
    private void applyFormat(String key) {
        String script = """
            (function() {
                const sel = window.getSelection();
                const info = getSelectionInfo(sel);
                if (!info) return 'no selection';
                try {
                    const host = chrome.webview.hostObjects.sync.editor;
                    const resultJson = host.handleKeyDown(
                        '%s', true, false,
                        info.startId, info.startOffset,
                        info.endId, info.endOffset
                    );
                    if (resultJson) {
                        const result = JSON.parse(resultJson);
                        executeCommands(result.commands);
                    }
                    return 'applied';
                } catch (e) {
                    return 'error: ' + e.message;
                }
            })()
            """.formatted(key);

        webView.executeScript(script, result -> {
            getDisplay().asyncExec(() -> {
                log.debug("applyFormat({}) result: {}", key, result);
                statusLabel.setText(key.equals("b") ? "Bold applied" : "Italic applied");
            });
        });
    }

    /**
     * Generates the editor HTML with embedded JavaScript.
     * The JavaScript is a thin layer - it only captures events and executes commands.
     */
    private String generateEditorHtml() {
        // Get initial content from document model
        String initialContent = document.toBodyHtml();

        return """
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8">
    <title>Literator POC</title>
    <style>
        * { box-sizing: border-box; }
        body {
            font-family: 'Segoe UI', sans-serif;
            font-size: 14px;
            line-height: 1.6;
            margin: 0;
            padding: 20px;
            background: white;
        }
        #editor {
            outline: none;
            min-height: 300px;
        }
        #editor p {
            margin: 0 0 0.5em 0;
        }
        #editor:focus {
            outline: none;
        }
        #debug {
            position: fixed;
            bottom: 0;
            left: 0;
            right: 0;
            background: #f0f0f0;
            padding: 5px 10px;
            font-size: 11px;
            font-family: monospace;
            border-top: 1px solid #ccc;
        }
    </style>
</head>
<body>
    <div id="editor" contenteditable="true">
%s    </div>
    <div id="debug">Ready</div>

<script>
// ========== Literator POC - JavaScript Layer ==========
// This is a THIN layer. All logic is in Java.
// JS only: captures events, calls Java, executes DOM commands.

const editor = document.getElementById('editor');
const debug = document.getElementById('debug');
let hostReady = false;

function log(msg) {
    debug.textContent = msg;
    console.log('[Literator]', msg);
}

// Wait for host object to be available
function waitForHost(callback, attempts = 0) {
    if (attempts > 50) {
        log('ERROR: Host object not available after 5s');
        return;
    }
    try {
        const host = chrome.webview.hostObjects.sync.editor;
        if (host) {
            hostReady = true;
            log('Host ready');
            callback();
            return;
        }
    } catch (e) {
        // Not ready yet
    }
    setTimeout(() => waitForHost(callback, attempts + 1), 100);
}

// ========== Event Handlers ==========

function handleBeforeInput(e) {
    if (!hostReady) return;

    e.preventDefault();  // CRITICAL: prevent browser from modifying DOM

    const sel = window.getSelection();
    const info = getCaretInfo(sel);
    if (!info) {
        log('No caret info');
        return;
    }

    const startTime = performance.now();

    try {
        const host = chrome.webview.hostObjects.sync.editor;
        const resultJson = host.handleInput(
            e.inputType,
            e.data || '',
            info.elementId,
            info.offset
        );

        const endTime = performance.now();
        window.lastLatencyMs = (endTime - startTime).toFixed(2);

        if (resultJson) {
            const result = JSON.parse(resultJson);
            executeCommands(result.commands);
        }

        log('Input: ' + e.inputType + ' | ' + window.lastLatencyMs + 'ms');
    } catch (err) {
        log('ERROR: ' + err.message);
        console.error(err);
    }
}

function handleKeyDown(e) {
    if (!hostReady) return;

    // Only handle Ctrl+B and Ctrl+I
    if (!e.ctrlKey) return;
    if (e.key !== 'b' && e.key !== 'B' && e.key !== 'i' && e.key !== 'I') return;

    e.preventDefault();

    const sel = window.getSelection();
    const selInfo = getSelectionInfo(sel);
    if (!selInfo) return;

    try {
        const host = chrome.webview.hostObjects.sync.editor;
        const resultJson = host.handleKeyDown(
            e.key.toLowerCase(),
            e.ctrlKey,
            e.shiftKey,
            selInfo.startId, selInfo.startOffset,
            selInfo.endId, selInfo.endOffset
        );

        if (resultJson) {
            const result = JSON.parse(resultJson);
            executeCommands(result.commands);
        }

        log('KeyDown: Ctrl+' + e.key.toUpperCase());
    } catch (err) {
        log('ERROR: ' + err.message);
    }
}

function handleSelectionChange() {
    if (!hostReady) return;

    const sel = window.getSelection();
    const info = getSelectionInfo(sel);
    if (!info) return;

    try {
        const host = chrome.webview.hostObjects.sync.editor;
        host.handleSelectionChange(
            info.startId, info.startOffset,
            info.endId, info.endOffset
        );
    } catch (err) {
        // Ignore - selection tracking is not critical
    }
}

// ========== DOM Helpers ==========

function getCaretInfo(sel) {
    if (!sel || sel.rangeCount === 0) return null;

    const range = sel.getRangeAt(0);
    let node = range.startContainer;
    let offset = range.startOffset;

    // Find the paragraph element
    let para = node;
    while (para && para.nodeName !== 'P') {
        if (para === editor) {
            // Caret is directly in editor, not in a paragraph
            return null;
        }
        para = para.parentNode;
    }

    if (!para || !para.id) return null;

    // Calculate offset within paragraph text
    const textOffset = getTextOffset(para, node, offset);

    return {
        elementId: para.id,
        offset: textOffset
    };
}

function getSelectionInfo(sel) {
    if (!sel || sel.rangeCount === 0) return null;

    const range = sel.getRangeAt(0);

    const start = findParagraphAndOffset(range.startContainer, range.startOffset);
    const end = findParagraphAndOffset(range.endContainer, range.endOffset);

    if (!start || !end) return null;

    return {
        startId: start.elementId,
        startOffset: start.offset,
        endId: end.elementId,
        endOffset: end.offset
    };
}

function findParagraphAndOffset(node, offset) {
    let para = node;
    while (para && para.nodeName !== 'P') {
        if (para === editor) return null;
        para = para.parentNode;
    }
    if (!para || !para.id) return null;

    return {
        elementId: para.id,
        offset: getTextOffset(para, node, offset)
    };
}

function getTextOffset(para, node, nodeOffset) {
    // Walk the tree to count characters before this position
    let offset = 0;
    const walker = document.createTreeWalker(para, NodeFilter.SHOW_TEXT);
    let textNode;

    while ((textNode = walker.nextNode())) {
        if (textNode === node) {
            return offset + nodeOffset;
        }
        offset += textNode.length;
    }

    // Node not found in tree - might be element node
    if (node === para) {
        // Offset is child index
        for (let i = 0; i < nodeOffset && i < para.childNodes.length; i++) {
            const child = para.childNodes[i];
            offset += child.textContent ? child.textContent.length : 0;
        }
    }

    return offset;
}

// ========== Command Executor ==========

function executeCommands(commands) {
    if (!commands) return;

    for (const cmd of commands) {
        try {
            executeCommand(cmd);
        } catch (err) {
            console.error('Command failed:', cmd, err);
        }
    }
}

function executeCommand(cmd) {
    switch (cmd.type) {
        case 'setText': {
            const el = document.getElementById(cmd.elementId);
            if (el) el.textContent = cmd.text;
            break;
        }

        case 'setInnerHtml': {
            const el = document.getElementById(cmd.elementId);
            if (el) el.innerHTML = cmd.html;
            break;
        }

        case 'createElement': {
            const newEl = document.createElement(cmd.tag);
            newEl.id = cmd.id;
            if (cmd.text !== undefined) newEl.textContent = cmd.text;

            const afterEl = document.getElementById(cmd.afterId);
            if (afterEl && afterEl.nextSibling) {
                afterEl.parentNode.insertBefore(newEl, afterEl.nextSibling);
            } else if (afterEl) {
                afterEl.parentNode.appendChild(newEl);
            } else {
                editor.appendChild(newEl);
            }
            break;
        }

        case 'removeElement': {
            const el = document.getElementById(cmd.elementId);
            if (el) el.remove();
            break;
        }

        case 'setCaret': {
            const el = document.getElementById(cmd.elementId);
            if (!el) break;

            setCaretPosition(el, cmd.offset);
            break;
        }

        case 'setSelection': {
            const startEl = document.getElementById(cmd.startId);
            const endEl = document.getElementById(cmd.endId);
            if (!startEl || !endEl) break;

            const range = document.createRange();
            const startPos = findNodeAtOffset(startEl, cmd.startOffset);
            const endPos = findNodeAtOffset(endEl, cmd.endOffset);

            if (startPos && endPos) {
                range.setStart(startPos.node, startPos.offset);
                range.setEnd(endPos.node, endPos.offset);
                const sel = window.getSelection();
                sel.removeAllRanges();
                sel.addRange(range);
            }
            break;
        }

        case 'regenerateBody': {
            editor.innerHTML = cmd.html;
            break;
        }

        default:
            console.warn('Unknown command:', cmd.type);
    }
}

function setCaretPosition(element, offset) {
    const pos = findNodeAtOffset(element, offset);
    if (!pos) return;

    const range = document.createRange();
    range.setStart(pos.node, pos.offset);
    range.collapse(true);

    const sel = window.getSelection();
    sel.removeAllRanges();
    sel.addRange(range);
}

function findNodeAtOffset(element, targetOffset) {
    const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
    let node;
    let currentOffset = 0;

    while ((node = walker.nextNode())) {
        const nodeLen = node.length;
        if (currentOffset + nodeLen >= targetOffset) {
            return {
                node: node,
                offset: targetOffset - currentOffset
            };
        }
        currentOffset += nodeLen;
    }

    // Offset beyond text - return end of last text node or element
    const lastText = walker.currentNode;
    if (lastText && lastText.nodeType === Node.TEXT_NODE) {
        return { node: lastText, offset: lastText.length };
    }

    // No text nodes - create one
    if (element.childNodes.length === 0) {
        const textNode = document.createTextNode('');
        element.appendChild(textNode);
        return { node: textNode, offset: 0 };
    }

    return { node: element, offset: element.childNodes.length };
}

// ========== Initialize ==========

editor.addEventListener('beforeinput', handleBeforeInput);
editor.addEventListener('keydown', handleKeyDown);
document.addEventListener('selectionchange', handleSelectionChange);

waitForHost(() => {
    log('Literator POC ready - type to test');
    editor.focus();
});

</script>
</body>
</html>
""".formatted(initialContent);
    }

    @Override
    public void dispose() {
        if (arena != null) {
            try {
                arena.close();
            } catch (Exception e) {
                log.warn("Error closing arena", e);
            }
        }
        super.dispose();
    }
}
