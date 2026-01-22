package com.sodol.japp.subapps.poc.literator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.swt.DS_SashForm;
import com.sodol.japp.literator.ChapterCollection;
import com.sodol.japp.literator.Title;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMBatchTree;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMSourceView;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class LiteratorPoc_01_Frame extends SingletonFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Persistence - sash weights as individual fields (ORM doesn't support arrays)
    @DS_ORM protected int webViewWeight = 40;
    @DS_ORM protected int sourceViewWeight = 30;
    @DS_ORM protected int actualDomWeight = 30;

    // UI components
    private DS_SashForm mainSash;
    private DS_WebView2 webView;
    private DOMSourceView sourceView;

    private DOMBatchTree tree;
    private DS_HostObject caretHost;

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

    // === Persistence ===

    @Override
    public ObjectNode getPersistenceSuffix() {
        int[] w = mainSash.getWeights();
        webViewWeight = w[0];
        sourceViewWeight = w[1];
        actualDomWeight = w[2];
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        mainSash.setWeights(new int[]{webViewWeight, sourceViewWeight, actualDomWeight});
        mainSash.layout(true);
    }

    // === Content ===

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

        // Main SashForm: 3 columns
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left: Container with 10px margin for DS_WebView2
        Composite leftContainer = new Composite(mainSash, SWT.NONE);
        GridLayout leftLayout = new GridLayout(1, false);
        leftLayout.marginWidth = 10;
        leftLayout.marginHeight = 10;
        leftContainer.setLayout(leftLayout);

        webView = new DS_WebView2(leftContainer, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Center: DOMSourceView (Java model) - minimal test
        sourceView = new DOMSourceView(mainSash, SWT.BORDER);

        // Right: Actual DOM view (HTML)
        actualDomText = new Text(mainSash, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);

        // Apply persisted (or default) weights
        mainSash.setWeights(new int[]{webViewWeight, sourceViewWeight, actualDomWeight});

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
        tree = new DOMBatchTree(this::domBatchFlushUpdates);
        sourceView.setTree(tree);
        tree.createEditor();
        setupInputInterceptHost();
        setupCaretSyncHost();
    }

    private void setupInputInterceptHost() {
        caretHost = new DS_HostObject("caretTracker");
        caretHost.addMethod("handleInput", args -> {
            String inputType = args.length > 0 && args[0] != null ? args[0].toString() : "";
            String data = args.length > 1 && args[1] != null ? args[1].toString() : "";
            String elementId = args.length > 2 && args[2] != null ? args[2].toString() : "";
            int offset = args.length > 3 && args[3] instanceof Number ? ((Number) args[3]).intValue() : 0;

            BaseElement element = tree.getElementById(elementId);
            if (element == null) {
                log.debug("handleInput: unknown element {}", elementId);
                return false;
            }

            boolean allowed = element.handleInput(inputType, data, offset);

            if (allowed && "insertText".equals(inputType)) {
                element.syncInsertText(offset, data);
            }

            if (!allowed) {
                log.debug("handleInput: blocked {} on {}", inputType, element.getClass().getSimpleName());
            }

            return allowed;
        });
        webView.addHostObjectToScript("caretTracker", caretHost);
        log.info("Input intercept host registered");
    }

    // === Document initialization ===

    private void loadTestContent() {
        Title title = new Title("My Document");
        tree.getEditor().addChild(title);

        ChapterCollection chapters = new ChapterCollection();
        tree.getEditor().addChild(chapters);

        chapters.addChapter("Chapter 1: Introduction",
            "This is the first paragraph of chapter one.",
            "This is the second paragraph with more content.");

        chapters.addChapter("Chapter 2: Details",
            "This is the first paragraph of chapter two.");

        log.info("Document initialized: title + 2 chapters");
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

                let node = sel.anchorNode;
                let el = node.nodeType === 3 ? node.parentElement : node;
                if (!el || !el.id) return;

                const start = performance.now();
                const allow = chrome.webview.hostObjects.sync.caretTracker.handleInput(
                    e.inputType,
                    e.data || '',
                    el.id,
                    sel.anchorOffset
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
        log.info("SourceView stats: {}", sourceView.getStats());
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

        webView.executeScript("document.documentElement.outerHTML", result -> {
            getDisplay().asyncExec(() -> {
                if (result != null) {
                    actualDomText.setText(unescapeJsonString(result));
                } else {
                    actualDomText.setText("Error fetching DOM");
                }
            });
        });
    }

    private String unescapeJsonString(String jsonString) {
        if (jsonString == null) return "";
        try {
            return JSON.readValue(jsonString, String.class);
        } catch (Exception e) {
            return jsonString;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

}
