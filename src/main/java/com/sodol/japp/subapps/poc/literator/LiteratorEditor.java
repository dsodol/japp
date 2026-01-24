package com.sodol.japp.subapps.poc.literator;

import com.sodol.japp.literator.BodyElement;
import com.sodol.japp.literator.EditorDiv;
import com.sodol.japp.literator.HeadElement;
import com.sodol.japp.literator.HtmlElement;
import com.sodol.japp.literator.Title;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMBatchTree;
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
    private final HeadElement head;
    private final BodyElement body;
    private final EditorDiv editor;

    private LiteratorHostObject host;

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

        // Create HTML structure
        HtmlElement html = new HtmlElement();
        head = new HeadElement();
        html.addChild(head);
        body = new BodyElement();
        html.addChild(body);
        tree.setRoot(html);

        // Create editor div inside body
        editor = new EditorDiv();
        body.addChild(editor);

        // Default content: empty title
        editor.addChild(new Title(""));

        log.debug("LiteratorEditor created");
    }

    // === Public API ===

    public DOMBatchTree getTree() {
        return tree;
    }

    public EditorDiv getEditorRoot() {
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
        setupHost();

        if (pendingRefresh) {
            pendingRefresh = false;
            refresh();
        }
    }

    private boolean filterAcceleratorKey(int virtualKey, boolean ctrl, boolean shift, boolean alt) {
        boolean isArrowKey = virtualKey == 0x25 || virtualKey == 0x26 ||
                             virtualKey == 0x27 || virtualKey == 0x28;

        // Plain arrow keys
        if (!ctrl && !shift && !alt && isArrowKey) {
            return true;
        }

        // Ctrl+arrow keys
        if (ctrl && !shift && !alt && isArrowKey) {
            return true;
        }

        return false;
    }

    private void setupHost() {
        host = new LiteratorHostObject();
        host.setOnHandleInput(this::onHandleInput);
        host.setOnSelectionChange(this::onSelectionChange);
        webView.addHostObjectToScript("caretTracker", host);
        log.info("Host object registered");
    }

    private void flushDomUpdates(String js) {
        if (webView != null && webViewReady) {
            log.trace("Executing script {}", js);
            webView.executeScript(js, null);
        }
        else {
            log.trace("Script execution requested but webview null or not ready: {}", js);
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
                const start = performance.now();
                const allow = chrome.webview.hostObjects.sync.caretTracker.handleInput(
                    e.inputType,
                    e.data || '',
                    sel.anchorNode?.nodeType,
                    sel.anchorNode?.parentElement?.id,
                    sel.anchorNode?.id,
                    sel.anchorOffset,
                    sel.focusNode?.nodeType,
                    sel.focusNode?.parentElement?.id,
                    sel.focusNode?.id,
                    sel.focusOffset
                );
                const elapsed = performance.now() - start;
                inputStats.count++;
                inputStats.totalMs += elapsed;
                inputStats.minMs = Math.min(inputStats.minMs, elapsed);
                inputStats.maxMs = Math.max(inputStats.maxMs, elapsed);
                if (!allow) e.preventDefault();
            });

            function getInputStats() {
                if (inputStats.count === 0) return JSON.stringify({ count: 0, avgMs: 0, minMs: 0, maxMs: 0 });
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
            const jlog = chrome.webview.hostObjects.sync.caretTracker.log;

            window.onerror = function(message, source, lineno, colno, error) {
                jlog("ERROR", "JS ERROR: " + message + " at " + source + ":" + lineno + ":" + colno);
                return false;
            };
            window.onunhandledrejection = function(event) {
                jlog("ERROR", "JS UNHANDLED REJECTION: " + event.reason);
            };

            function setCaret(elementId, offset) {
                const el = document.getElementById(elementId);
                if (!el) return;
                const range = document.createRange();
                // If element has a text node child, set caret in the text node
                if (el.firstChild && el.firstChild.nodeType === 3) {
                    range.setStart(el.firstChild, offset);
                } else {
                    range.setStart(el, offset);
                }
                range.collapse(true);
                const sel = window.getSelection();
                sel.removeAllRanges();
                sel.addRange(range);
            }

            document.addEventListener('selectionchange', () => {
                const sel = window.getSelection();
                chrome.webview.hostObjects.sync.caretTracker.onSelectionChange(
                    sel.anchorNode?.nodeType,
                    sel.anchorNode?.parentElement?.id,
                    sel.anchorNode?.id,
                    sel.anchorOffset,
                    sel.focusNode?.nodeType,
                    sel.focusNode?.parentElement?.id,
                    sel.focusNode?.id,
                    sel.focusOffset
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

    // ========================================================================
    // JS → Java Handlers (receive typed args from LiteratorHostObject)
    // ========================================================================

    /**
     * Handles input events from the browser.
     * Called synchronously — must return before the browser event completes.
     *
     * <p><b>JS source:</b></p>
     * <pre>{@code
     * document.addEventListener('beforeinput', (e) => {
     *     const sel = window.getSelection();
     *     const allow = chrome.webview.hostObjects.sync.caretTracker.handleInput(
     *         e.inputType,                      // "insertText", "deleteContentBackward", etc.
     *         e.data || '',                     // inserted text, or empty
     *         sel.anchorNode?.nodeType,         // 1=Element, 3=Text, undefined if null
     *         sel.anchorNode?.parentElement?.id,// parent element's id
     *         sel.anchorNode?.id,               // self id (undefined for text nodes)
     *         sel.anchorOffset,                 // offset in anchor node
     *         sel.focusNode?.nodeType,
     *         sel.focusNode?.parentElement?.id,
     *         sel.focusNode?.id,
     *         sel.focusOffset
     *     );
     *     if (!allow) e.preventDefault();
     * });
     * }</pre>
     *
     * <p><b>Semantics:</b></p>
     * <ul>
     *   <li>anchorNode/focusNode: where selection starts/ends (can be same for caret)</li>
     *   <li>nodeType 3 (Text): offset is character position in text content</li>
     *   <li>nodeType 1 (Element): offset is child index</li>
     *   <li>For text nodes, use parentElement.id to find the Java element</li>
     * </ul>
     *
     * @return true to allow browser default, false to preventDefault()
     */
    private boolean onHandleInput(LiteratorHostObject.HandleInputArgs args) {
        log.trace("onHandleInput: {}", args);

        BaseElement anchorElement = resolveElement(args.anchor());
        if (anchorElement == null) {
            log.debug("onHandleInput: cannot resolve anchor element {}", args.anchor());
            return false;
        }

        BaseElement focusElement = resolveElement(args.focus());
        String focusElementId = focusElement != null ? focusElement.getId() : null;

        boolean handled;
        if (args.isCollapsed()) {
            handled = anchorElement.handleInput(args.inputType(), args.data(), args.anchor().offset());
        } else {
            handled = anchorElement.handleInputWithSelection(
                    args.inputType(), args.data(), args.anchor().offset(), focusElementId, args.focus().offset());
        }

        if (!handled) {
            log.debug("onHandleInput: blocked {} on {}", args.inputType(), anchorElement.getClass().getSimpleName());
            // Element may have modified DOM model — flush pending changes to browser
            getDisplay().asyncExec(new FlushPendingChangesRunnable());
        }

        return handled;
    }

    /**
     * Handles selection change events from the browser.
     * May redirect caret to proper target element.
     *
     * <p><b>JS source:</b></p>
     * <pre>{@code
     * document.addEventListener('selectionchange', () => {
     *     const sel = window.getSelection();
     *     chrome.webview.hostObjects.sync.caretTracker.onSelectionChange(
     *         sel.anchorNode?.nodeType,         // 1=Element, 3=Text, undefined if null
     *         sel.anchorNode?.parentElement?.id,// parent element's id
     *         sel.anchorNode?.id,               // self id (undefined for text nodes)
     *         sel.anchorOffset,                 // offset in anchor node
     *         sel.focusNode?.nodeType,
     *         sel.focusNode?.parentElement?.id,
     *         sel.focusNode?.id,
     *         sel.focusOffset
     *     );
     * });
     * }</pre>
     *
     * <p><b>Semantics:</b></p>
     * <ul>
     *   <li>Called on every selection change (click, arrow keys, drag)</li>
     *   <li>May redirect caret via setCaret() if element is not a valid caret target</li>
     *   <li>Notifies selectionChangeListener after resolving to Java elements</li>
     * </ul>
     */
    private void onSelectionChange(LiteratorHostObject.SelectionChangeArgs args) {
        log.trace("onSelectionChange: {}", args);

        BaseElement element = resolveElement(args.anchor());
        if (element == null) {
            log.trace("onSelectionChange: cannot resolve element {}", args.anchor());
            return;
        }

        log.trace("onSelectionChange: element={} ({})", element, element.getClass().getSimpleName());

        BaseElement target = element.getCaretTarget();
        log.trace("onSelectionChange: getCaretTarget() returned {} ({})",
                target, target != null ? target.getClass().getSimpleName() : "null");

        if (target != null && target != element) {
            String js = String.format("setCaret('%s', %d)", target.getId(), 0);
            log.trace("onSelectionChange: redirecting caret, executing: {}", js);
            getDisplay().asyncExec(new SetCaretRunnable(js));
            return;
        }

        log.trace("onSelectionChange: already on target, notifying listener");

        if (selectionChangeListener != null) {
            String anchorElementId = element.getId();
            BaseElement focusElement = resolveElement(args.focus());
            String focusElementId = focusElement != null ? focusElement.getId() : anchorElementId;
            getDisplay().asyncExec(new NotifySelectionRunnable(
                    anchorElementId, args.anchor().offset(), focusElementId, args.focus().offset()));
        }
    }

    /**
     * Resolves a SelectionPoint to a BaseElement in the tree.
     */
    private BaseElement resolveElement(LiteratorHostObject.SelectionPoint point) {
        return tree.getElementById(point.elementId());
    }

    // Runnable classes to avoid lambdas in asyncExec

    private class SetCaretRunnable implements Runnable {
        private final String js;

        SetCaretRunnable(String js) {
            this.js = js;
        }

        @Override
        public void run() {
            webView.executeScript(js, null);
        }
    }

    private class NotifySelectionRunnable implements Runnable {
        private final String anchorElementId;
        private final int anchorOffset;
        private final String focusElementId;
        private final int focusOffset;

        NotifySelectionRunnable(String anchorElementId, int anchorOffset,
                                String focusElementId, int focusOffset) {
            this.anchorElementId = anchorElementId;
            this.anchorOffset = anchorOffset;
            this.focusElementId = focusElementId;
            this.focusOffset = focusOffset;
        }

        @Override
        public void run() {
            selectionChangeListener.onSelectionChange(anchorElementId, anchorOffset, focusElementId, focusOffset);
        }
    }

    private class FlushPendingChangesRunnable implements Runnable {
        @Override
        public void run() {
            tree.flushUpdates();
        }
    }
}
