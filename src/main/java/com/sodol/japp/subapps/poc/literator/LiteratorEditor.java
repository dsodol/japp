package com.sodol.japp.subapps.poc.literator;

import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMBatchTree;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Reusable Literator editor component.
 *
 * Contains:
 * - Toolbar (empty, caller adds buttons)
 * - WebView (contenteditable rendering)
 * - DOMBatchTree (document model)
 *
 * Handles:
 * - Input interception (browser → Java)
 * - Caret sync (browser → Java)
 * - DOM updates (Java → browser)
 */
public class LiteratorEditor extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final DOMBatchTree tree;
    private final DS_WebView2 webView;
    private final Composite toolbar;

    // HTML structure — owned by this editor, not the tree
    private final BaseElement head;
    private final BaseElement body;
    private final BaseElement editor;

    private DS_HostObject inputHost;

    public LiteratorEditor(Composite parent, int style) {
        super(parent, style);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Toolbar at top (empty, caller can add buttons)
        toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        RowLayout toolbarLayout = new RowLayout(SWT.HORIZONTAL);
        toolbarLayout.marginHeight = 4;
        toolbarLayout.marginWidth = 4;
        toolbarLayout.spacing = 10;
        toolbar.setLayout(toolbarLayout);

        // WebView filling the rest
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Tree with flush callback
        tree = new DOMBatchTree(this::flushDomUpdates, true);

        // Create HTML structure (client's responsibility, not the tree's)
        BaseElement html = new BaseElement("html");
        html.setId("___internal_id_html");

        head = new BaseElement("head");
        head.setId("___internal_id_head");
        html.addChild(head);

        body = new BaseElement("body");
        body.setId("___internal_id_body");
        html.addChild(body);

        tree.setRoot(html);

        // Create editor div inside body
        editor = new BaseElement("div");
        editor.setId("___internal_id_editor");
        editor.setAttribute("contenteditable", "true");
        editor.setAttribute("spellcheck", "false");
        body.addChild(editor);

        log.debug("LiteratorEditor created");
    }

    // === Public API ===

    public DOMBatchTree getTree() {
        return tree;
    }

    public BaseElement getEditorRoot() {
        return editor;
    }

    public Composite getToolbar() {
        return toolbar;
    }

    public DS_WebView2 getWebView() {
        return webView;
    }

    /**
     * Sets callback for selection changes.
     * Called with full selection info when selection changes in browser.
     */
    public void setOnSelectionChange(SelectionChangeListener listener) {
        this.selectionChangeListener = listener;
    }

    private SelectionChangeListener selectionChangeListener;

    @FunctionalInterface
    public interface SelectionChangeListener {
        void onSelectionChange(String anchorElementId, int anchorOffset,
                               String focusElementId, int focusOffset);
    }

    /**
     * Refreshes the WebView with current tree content.
     * Call after adding/modifying content in the tree.
     */
    public void refresh() {
        if (webView == null || !webViewReady) {
            pendingRefresh = true;
            return;
        }
        String html = tree.getSnapshot();
        html = injectEditorStyles(html);
        html = injectInputInterceptJS(html);
        html = injectCaretSyncJS(html);
        webView.navigateToString(html);
    }

    // === Internal ===

    private boolean webViewReady = false;
    private boolean pendingRefresh = false;

    private void onWebViewReady() {
        log.info("WebView ready");
        webViewReady = true;

        webView.setAcceleratorKeyFilter(this::filterAcceleratorKey);
        setupInputInterceptHost();
        setupCaretSyncHost();

        if (pendingRefresh) {
            pendingRefresh = false;
            refresh();
        }
    }

    private boolean filterAcceleratorKey(int virtualKey, boolean ctrl, boolean shift, boolean alt) {
        // Block F5 (browser refresh)
        if (!ctrl && !shift && !alt && virtualKey == 0x74) {
            return false;
        }

        // Allow standard editing keys with Ctrl
        if (ctrl && !alt) {
            // Undo/redo/cut/copy/paste
            if (virtualKey == 'Z' || virtualKey == 'Y' ||
                virtualKey == 'X' || virtualKey == 'C' || virtualKey == 'V') {
                return true;
            }
            // Arrow keys for word navigation (Ctrl+Left/Right/Up/Down)
            if (virtualKey == 0x25 || virtualKey == 0x26 ||
                virtualKey == 0x27 || virtualKey == 0x28) {
                return true;
            }
            return false;  // Block other Ctrl combos
        }

        if (alt) {
            return false;  // Block Alt combos
        }

        // Allow everything else: arrow keys, letters, numbers, etc.
        return true;
    }

    private void setupInputInterceptHost() {
        inputHost = new DS_HostObject("caretTracker");
        inputHost.addMethod("handleInput", args -> {
            String inputType = args.length > 0 && args[0] != null ? args[0].toString() : "";
            String data = args.length > 1 && args[1] != null ? args[1].toString() : "";
            String anchorElementId = args.length > 2 && args[2] != null ? args[2].toString() : "";
            int anchorOffset = args.length > 3 && args[3] instanceof Number ? ((Number) args[3]).intValue() : 0;
            String focusElementId = args.length > 4 && args[4] != null ? args[4].toString() : "";
            int focusOffset = args.length > 5 && args[5] instanceof Number ? ((Number) args[5]).intValue() : 0;

            BaseElement anchorElement = tree.getElementById(anchorElementId);
            if (anchorElement == null) {
                log.debug("handleInput: unknown anchor element {}", anchorElementId);
                return false;
            }

            // Determine if collapsed (caret) or range selection
            boolean isCollapsed = anchorElementId.equals(focusElementId) && anchorOffset == focusOffset;

            boolean handled;
            if (isCollapsed) {
                // Caret — use existing single-offset logic
                handled = anchorElement.handleInput(inputType, data, anchorOffset);
            } else {
                // Range selection — use new selection-aware method
                handled = anchorElement.handleInputWithSelection(
                    inputType, data, anchorOffset, focusElementId, focusOffset);
            }

            if (!handled) {
                log.debug("handleInput: blocked {} on {}", inputType, anchorElement.getClass().getSimpleName());
            }

            return handled;
        });
        webView.addHostObjectToScript("caretTracker", inputHost);
        log.info("Input intercept host registered");
    }

    private void setupCaretSyncHost() {
        inputHost.addMethod("onSelectionChange", args -> {
            String anchorElementId = args.length > 0 && args[0] != null ? args[0].toString() : null;
            int anchorOffset = args.length > 1 && args[1] instanceof Number ? ((Number) args[1]).intValue() : 0;
            String focusElementId = args.length > 2 && args[2] != null ? args[2].toString() : null;
            int focusOffset = args.length > 3 && args[3] instanceof Number ? ((Number) args[3]).intValue() : 0;

            if (selectionChangeListener != null) {
                getDisplay().asyncExec(() -> selectionChangeListener.onSelectionChange(
                    anchorElementId, anchorOffset, focusElementId, focusOffset));
            }
            return null;
        });
    }

    private void flushDomUpdates(String js) {
        if (webView != null && webViewReady) {
            webView.executeScript(js, null);
        }
    }

    private String injectEditorStyles(String html) {
        String style = """
            <style>
                body { font-family: sans-serif; }
                #___internal_id_editor { padding: 20px; min-height: 200px; }
                p { margin: 0.5em 0; }
            </style>
            """;
        int i = html.indexOf("</head>");
        return i > 0 ? html.substring(0, i) + style + html.substring(i) : html;
    }

    private String injectInputInterceptJS(String html) {
        String script = """
            <script>
            const inputStats = { count: 0, totalMs: 0, minMs: Infinity, maxMs: 0 };

            document.addEventListener('beforeinput', (e) => {
                const sel = window.getSelection();
                if (!sel.rangeCount) return;

                let anchorNode = sel.anchorNode;
                let anchorEl = anchorNode.nodeType === 3 ? anchorNode.parentElement : anchorNode;
                if (!anchorEl || !anchorEl.id) return;

                let focusNode = sel.focusNode;
                let focusEl = focusNode.nodeType === 3 ? focusNode.parentElement : focusNode;
                if (!focusEl || !focusEl.id) return;

                const start = performance.now();
                const allow = chrome.webview.hostObjects.sync.caretTracker.handleInput(
                    e.inputType,
                    e.data || '',
                    anchorEl.id,
                    sel.anchorOffset,
                    focusEl.id,
                    sel.focusOffset
                );
                const elapsed = performance.now() - start;

                inputStats.count++;
                inputStats.totalMs += elapsed;
                inputStats.minMs = Math.min(inputStats.minMs, elapsed);
                inputStats.maxMs = Math.max(inputStats.maxMs, elapsed);

                if (!allow) {
                    e.preventDefault();
                }
            });

            function getInputStats() {
                if (inputStats.count === 0) {
                    return JSON.stringify({ count: 0, avgMs: 0, minMs: 0, maxMs: 0 });
                }
                return JSON.stringify({
                    count: inputStats.count,
                    avgMs: (inputStats.totalMs / inputStats.count).toFixed(3),
                    minMs: inputStats.minMs.toFixed(3),
                    maxMs: inputStats.maxMs.toFixed(3)
                });
            }
            </script>
            """;
        int i = html.lastIndexOf("</body>");
        return i > 0 ? html.substring(0, i) + script + html.substring(i) : html + script;
    }

    private String injectCaretSyncJS(String html) {
        String script = """
            <script>
            document.addEventListener('selectionchange', () => {
                const sel = window.getSelection();
                if (!sel.rangeCount) return;

                let anchorNode = sel.anchorNode;
                let anchorEl = anchorNode.nodeType === 3 ? anchorNode.parentElement : anchorNode;
                if (!anchorEl || !anchorEl.id) return;

                let focusNode = sel.focusNode;
                let focusEl = focusNode.nodeType === 3 ? focusNode.parentElement : focusNode;
                if (!focusEl || !focusEl.id) return;

                chrome.webview.hostObjects.sync.caretTracker.onSelectionChange(
                    anchorEl.id, sel.anchorOffset,
                    focusEl.id, sel.focusOffset
                );
            });
            </script>
            """;
        int i = html.lastIndexOf("</body>");
        return i > 0 ? html.substring(0, i) + script + html.substring(i) : html + script;
    }

    /**
     * Execute JavaScript in the WebView and get stats.
     */
    public void getInputStats(java.util.function.Consumer<String> callback) {
        if (webView != null && webViewReady) {
            webView.executeScript("getInputStats()", callback);
        }
    }
}
