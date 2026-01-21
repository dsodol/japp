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

import java.lang.invoke.MethodHandles;

public class LiteratorPoc_01_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DS_WebView2 webView;
    private DOMSourceView sourceView;

    private FormattedDOMTree tree;
    private BaseElement p1;
    private BaseElement p2;

    private DS_HostObject caretHost;

    // Phase 1 test UI
    private Text receivedCharsText;
    private Button allowCheckbox;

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

        // Separator line below toolbar (3px black)
        Composite separator = new Composite(this, SWT.NONE);
        separator.setBackground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        GridData sepData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sepData.heightHint = 3;
        separator.setLayoutData(sepData);

        // SashForm: left = webview, right = source view
        DS_SashForm sashForm = new DS_SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left: Container with 10px margin for DS_WebView2
        Composite leftContainer = new Composite(sashForm, SWT.NONE);
        GridLayout leftLayout = new GridLayout(1, false);
        leftLayout.marginWidth = 10;
        leftLayout.marginHeight = 10;
        leftContainer.setLayout(leftLayout);

        webView = new DS_WebView2(leftContainer, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Right: Source view
        Composite rightContainer = new Composite(sashForm, SWT.NONE);
        rightContainer.setLayout(new FillLayout());

        sourceView = new DOMSourceView(rightContainer, SWT.BORDER);

        // Set initial weights (60% webview, 40% source)
        sashForm.setWeights(new int[] { 60, 40 });

        log.debug("LiteratorPoc_01_Frame created");
    }

    // === WebView ready callback ===

    private void onWebViewReady() {
        log.info("onWebViewReady() - Phase 1: Input intercept test");

        // Phase 1: Only input interception
        setupInputInterceptHost();

        // Load simple test HTML
        String html = createTestHtml();
        html = injectInputInterceptJS(html);
        webView.navigateToString(html);
    }

    private String createTestHtml() {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <style>
                    body { font-family: sans-serif; padding: 20px; }
                    #editor { border: 1px solid #ccc; padding: 10px; min-height: 200px; }
                    p { margin: 0.5em 0; }
                </style>
            </head>
            <body>
                <div id="editor" contenteditable="true">
                    <p id="p1">First paragraph</p>
                    <p id="p2">Second paragraph</p>
                </div>
            </body>
            </html>
            """;
    }

    // === Phase 1: Input interception ===

    private void setupInputInterceptHost() {
        caretHost = new DS_HostObject("caretTracker");
        caretHost.addMethod("handleInsertText", args -> {
            String data = args.length > 0 && args[0] != null ? args[0].toString() : "";
            String elementId = args.length > 1 && args[1] != null ? args[1].toString() : "";
            int offset = args.length > 2 && args[2] instanceof Number ? ((Number) args[2]).intValue() : 0;

            // if (log.isDebugEnabled()) {
            //     log.debug("handleInsertText: data='{}', elementId={}, offset={}", data, elementId, offset);
            // }

            // Show received char in text field
            getDisplay().asyncExec(() -> receivedCharsText.append(data));

            // Return checkbox state (allow or reject)
            return allowCheckbox.getSelection();
        });
        webView.addHostObjectToScript("caretTracker", caretHost);
        log.info("Input intercept host registered");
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

    // === Phase 2: Caret sync (not called yet) ===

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

    // === Phase 2: Tree sync (not called yet) ===

    private void initializeTree() {
        tree = new FormattedDOMTree(this::domBatchFlushUpdates);
        sourceView.setTree(tree);

        BaseElement editor = tree.createEditor();
        // if (log.isTraceEnabled()) {
        //     log.trace("Created editor: {}", editor);
        // }

        p1 = new BaseElement("p");
        p1.setTextContent("First paragraph");
        editor.addChild(p1);

        p2 = new BaseElement("p");
        p2.setTextContent("Second paragraph");
        editor.addChild(p2);

        log.info("Tree initialized with {} paragraphs", editor.getChildCount());
    }

    private void applyTreeChangesTest() {
        p1.setTextContent("First paragraph - MODIFIED");
        p2.setAttribute("style", "color: red");

        BaseElement p3 = new BaseElement("p");
        p3.setTextContent("Third paragraph - ADDED");
        tree.getEditor().addChild(p3);

        tree.flushUpdates();
    }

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

}
