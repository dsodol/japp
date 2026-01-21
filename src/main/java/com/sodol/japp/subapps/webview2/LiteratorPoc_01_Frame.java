package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.swt.DS_SashForm;
import com.sodol.japp.subapps.webview2.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.webview2.dom_batch_tree.DOMSourceView;
import com.sodol.japp.subapps.webview2.dom_batch_tree.FormattedDOMTree;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.lang.invoke.MethodHandles;

public class LiteratorPoc_01_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DS_WebView2 webView;
    private DOMSourceView sourceView;

    private FormattedDOMTree tree;
    private DS_HostObject caretHost;

    // Test UI
    private Text receivedCharsText;
    private Button allowCheckbox;

    // Actual DOM view
    private Text actualDomText;
    private Button autoRefreshCheckbox;
    private Runnable refreshTimerTask;

    public LiteratorPoc_01_Frame(Subapp owner) {
        super(owner);
        createContent();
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

        // Toolbar area with test UI
        Composite toolbarArea = new Composite(this, SWT.BORDER);
        toolbarArea.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.marginHeight = 4;
        rowLayout.marginWidth = 4;
        rowLayout.spacing = 10;
        toolbarArea.setLayout(rowLayout);

        allowCheckbox = new Button(toolbarArea, SWT.CHECK);
        allowCheckbox.setText("Allow input");
        allowCheckbox.setSelection(true);

        receivedCharsText = new Text(toolbarArea, SWT.BORDER | SWT.READ_ONLY);
        receivedCharsText.setMessage("Received chars appear here");

        Button statsButton = new Button(toolbarArea, SWT.PUSH);
        statsButton.setText("Log Stats");
        statsButton.addListener(SWT.Selection, e -> logInputStats());

        autoRefreshCheckbox = new Button(toolbarArea, SWT.CHECK);
        autoRefreshCheckbox.setText("Auto-refresh DOM (1s)");
        setupAutoRefresh();

        // Separator line below toolbar (3px black)
        Composite separator = new Composite(this, SWT.NONE);
        separator.setBackground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        GridData sepData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sepData.heightHint = 3;
        separator.setLayoutData(sepData);

        // Main SashForm: left = webview, right = nested sash
        DS_SashForm mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left: Container with 10px margin for DS_WebView2
        Composite leftContainer = new Composite(mainSash, SWT.NONE);
        GridLayout leftLayout = new GridLayout(1, false);
        leftLayout.marginWidth = 10;
        leftLayout.marginHeight = 10;
        leftContainer.setLayout(leftLayout);

        webView = new DS_WebView2(leftContainer, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Right: Nested vertical SashForm
        DS_SashForm rightSash = new DS_SashForm(mainSash, SWT.VERTICAL);

        // Right top: DOMSourceView (Java model)
        sourceView = new DOMSourceView(rightSash, SWT.BORDER);

        // Right bottom: Actual DOM view (browser DOM via CDP)
        actualDomText = new Text(rightSash, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
        actualDomText.setFont(sourceView.getFont());

        // Set weights: 50% webview, 50% right panel (split 50/50 between source and actual)
        mainSash.setWeights(new int[] { 50, 50 });
        rightSash.setWeights(new int[] { 50, 50 });

        log.debug("LiteratorPoc_01_Frame created");
    }

    // === WebView ready callback ===

    private void onWebViewReady() {
        log.info("onWebViewReady()");

        initializeEditor();   // functionality
        loadTestContent();    // test - can be replaced with real document loading

        String html = tree.getSnapshot();
        html = injectEditorStyles(html);
        html = injectInputInterceptJS(html);
        html = injectCaretSyncJS(html);
        webView.navigateToString(html);

        // Initial DOM refresh (with small delay for page load)
        getDisplay().timerExec(500, this::refreshActualDom);
    }

    // === Editor initialization (functionality) ===

    private void initializeEditor() {
        tree = new FormattedDOMTree(this::domBatchFlushUpdates);
        sourceView.setTree(tree);
        tree.createEditor();
        setupInputInterceptHost();
        setupCaretSyncHost();
    }

    private void setupInputInterceptHost() {
        caretHost = new DS_HostObject("caretTracker");
        caretHost.addMethod("handleInsertText", args -> {
            String data = args.length > 0 && args[0] != null ? args[0].toString() : "";
            String elementId = args.length > 1 && args[1] != null ? args[1].toString() : "";
            int offset = args.length > 2 && args[2] instanceof Number ? ((Number) args[2]).intValue() : 0;

            // Find element in tree
            BaseElement element = tree.getElementById(elementId);
            if (element == null) {
                return false;  // reject - unknown element
            }

            // Java decides: update model
            element.syncInsertText(offset, data);

            // Update UI
            getDisplay().asyncExec(() -> {
                receivedCharsText.append(data);
                sourceView.setCaretPosition(elementId, offset + data.length());
            });

            return allowCheckbox.getSelection();  // allow/reject based on checkbox
        });
        webView.addHostObjectToScript("caretTracker", caretHost);
        log.info("Input intercept host registered");
    }

    // === Test content (replaceable) ===

    private void loadTestContent() {
        BaseElement p1 = new BaseElement("p");
        p1.setTextContent("First paragraph");
        tree.getEditor().addChild(p1);

        BaseElement p2 = new BaseElement("p");
        p2.setTextContent("Second paragraph");
        tree.getEditor().addChild(p2);

        log.info("Test content loaded: {} paragraphs", tree.getEditor().getChildCount());
    }

    private String injectEditorStyles(String html) {
        String style = """
            <style>
                body { font-family: sans-serif; padding: 20px; }
                #___internal_id_editor { border: 1px solid #ccc; padding: 10px; min-height: 200px; }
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
                if (e.inputType === 'insertText' && e.data) {
                    const sel = window.getSelection();
                    if (!sel.rangeCount) return;
                    let node = sel.anchorNode;
                    let el = node.nodeType === 3 ? node.parentElement : node;
                    if (el && el.id) {
                        const start = performance.now();
                        const allow = chrome.webview.hostObjects.sync.caretTracker.handleInsertText(
                            e.data, el.id, sel.anchorOffset
                        );
                        const elapsed = performance.now() - start;

                        inputStats.count++;
                        inputStats.totalMs += elapsed;
                        inputStats.minMs = Math.min(inputStats.minMs, elapsed);
                        inputStats.maxMs = Math.max(inputStats.maxMs, elapsed);

                        if (!allow) {
                            e.preventDefault();
                        }
                    }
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

    // === Caret sync ===

    private void setupCaretSyncHost() {
        caretHost.addMethod("onCaretMove", args -> {
            String elementId = args.length > 0 && args[0] != null ? args[0].toString() : null;
            int offset = args.length > 1 && args[1] instanceof Number ? ((Number) args[1]).intValue() : 0;
            getDisplay().asyncExec(() -> sourceView.setCaretPosition(elementId, offset));
            return null;
        });
    }

    private String injectCaretSyncJS(String html) {
        String script = """
            <script>
            document.addEventListener('selectionchange', () => {
                const sel = window.getSelection();
                if (!sel.rangeCount) return;
                let node = sel.anchorNode;
                let el = node.nodeType === 3 ? node.parentElement : node;
                if (el && el.id) {
                    chrome.webview.hostObjects.sync.caretTracker.onCaretMove(el.id, sel.anchorOffset);
                }
            });
            </script>
            """;
        int i = html.lastIndexOf("</body>");
        return i > 0 ? html.substring(0, i) + script + html.substring(i) : html + script;
    }

    // === JS callback for programmatic DOM updates ===

    protected void domBatchFlushUpdates(String js) {
        // if (log.isTraceEnabled()) {
        //     log.trace("domBatchFlushUpdates() executing JS:\n{}", js);
        // }
        webView.executeScript(js, null);
    }

    private void logInputStats() {
        webView.executeScript("getInputStats()", result -> {
            log.info("Input stats: {}", result);
        });
    }

    // === Actual DOM view (browser DOM via Chrome DevTools Protocol) ===

    private void setupAutoRefresh() {
        autoRefreshCheckbox.addListener(SWT.Selection, e -> {
            if (autoRefreshCheckbox.getSelection()) {
                startAutoRefresh();
            } else {
                stopAutoRefresh();
            }
        });
    }

    private void startAutoRefresh() {
        refreshTimerTask = () -> {
            if (!isDisposed() && autoRefreshCheckbox.getSelection()) {
                refreshActualDom();
                getDisplay().timerExec(1000, refreshTimerTask);
            }
        };
        getDisplay().timerExec(0, refreshTimerTask);  // immediate first refresh
    }

    private void stopAutoRefresh() {
        refreshTimerTask = null;
    }

    private void refreshActualDom() {
        if (webView == null) return;

        webView.callDevToolsProtocolMethod("DOM.getDocument", "{\"depth\": -1}", result -> {
            getDisplay().asyncExec(() -> {
                if (result != null) {
                    actualDomText.setText(formatJson(result));
                } else {
                    actualDomText.setText("Error fetching DOM");
                }
            });
        });
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private String formatJson(String json) {
        if (json == null) return "null";
        try {
            Object tree = JSON.readTree(json);
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(tree);
        } catch (Exception e) {
            return json;  // return raw if parsing fails
        }
    }

}
