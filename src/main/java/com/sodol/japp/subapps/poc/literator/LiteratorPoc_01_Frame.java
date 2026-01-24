package com.sodol.japp.subapps.poc.literator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.swt.DS_SashForm;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMBatchTree;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMSourceView;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.JsoupConverter;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * POC frame for Literator editor.
 * Uses LiteratorEditor component with debug views.
 */
public class LiteratorPoc_01_Frame extends SingletonFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Persistence - sash weights
    @DS_ORM protected int editorWeight = 40;
    @DS_ORM protected int sourceViewWeight = 30;
    @DS_ORM protected int actualDomWeight = 30;

    // UI components
    private DS_SashForm mainSash;
    private LiteratorEditor editor;
    private DOMSourceView sourceView;
    private DOMSourceView actualDomView;

    // Auto-refresh
    private Button autoRefreshCheckbox;
    private Runnable refreshTimerTask;

    // Deferred heavy content creation
    private boolean heavyContentCreated = false;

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
        // Only read weights if heavy content exists (sash has children)
        if (heavyContentCreated) {
            int[] w = mainSash.getWeights();
            editorWeight = w[0];
            sourceViewWeight = w[1];
            actualDomWeight = w[2];
        }
        // Otherwise keep the current field values (defaults or previously loaded)
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        // Only apply weights if heavy content already created;
        // otherwise createHeavyContent() will use the loaded field values
        if (heavyContentCreated) {
            mainSash.setWeights(new int[]{editorWeight, sourceViewWeight, actualDomWeight});
            mainSash.layout(true);
        }
    }

    // === Content ===

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // POC toolbar area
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

        Button refreshDomButton = new Button(toolbarArea, SWT.PUSH);
        refreshDomButton.setText("Refresh DOM");
        refreshDomButton.addListener(SWT.Selection, e -> refreshActualDom());

        autoRefreshCheckbox = new Button(toolbarArea, SWT.CHECK);
        autoRefreshCheckbox.setText("Auto-refresh DOM (1s)");
        setupAutoRefresh();

        Button insertTestTextButton = new Button(toolbarArea, SWT.PUSH);
        insertTestTextButton.setText("Insert Test Text");
        insertTestTextButton.addListener(SWT.Selection, e -> insertTestText());

        // Separator line
        Composite separator = new Composite(this, SWT.NONE);
        separator.setBackground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        GridData sepData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sepData.heightHint = 3;
        separator.setLayoutData(sepData);

        // Main sash: editor | sourceView | actualDom
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Apply weights (children will be added in createHeavyContent)
        // Weights will be reapplied after children are created

        log.debug("LiteratorPoc_01_Frame lightweight content created");
    }

    /**
     * Creates heavyweight components (WebView, DOMSourceViews).
     * Called on first visibility.
     */
    private void createHeavyContent() {
        // Editor (contains WebView)
        editor = new LiteratorEditor(mainSash, SWT.NONE);
        editor.getTree().setJavaControlledMode(true);

        // DOMSourceView (debug - shows Java model)
        sourceView = new DOMSourceView(mainSash, SWT.BORDER);
        sourceView.setTree(editor.getTree());

        // Actual DOM view (debug - shows browser DOM parsed with Jsoup)
        actualDomView = new DOMSourceView(mainSash, SWT.BORDER);

        // Wire selection sync to sourceView
        editor.setOnSelectionChange((anchorElementId, anchorOffset, focusElementId, focusOffset) -> {
            // For same-element selections, use anchor element with offsets
            // Cross-element selections: just show anchor position for now
            if (anchorElementId.equals(focusElementId)) {
                sourceView.setSelection(anchorElementId, anchorOffset, focusOffset);
            } else {
                sourceView.setSelection(anchorElementId, anchorOffset, anchorOffset);
            }
        });

        // Apply weights now that children exist
        mainSash.setWeights(new int[]{editorWeight, sourceViewWeight, actualDomWeight});

        // Refresh to show default content (empty title)
        editor.refresh();

        // Initial DOM refresh after page loads
        getDisplay().timerExec(500, this::refreshActualDom);

        // Re-layout to show new content
        mainSash.layout(true);
        layout(true);

        log.debug("LiteratorPoc_01_Frame heavyweight content created");
    }

    // === State Changes ===

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (!heavyContentCreated && isVisible(newState)) {
            createHeavyContent();
            heavyContentCreated = true;
        }
        super.onFrameStateChanged(oldState, newState);
    }

    private boolean isVisible(FrameState state) {
        return state == FrameState.ROUTED_FOREGROUND
            || state == FrameState.ACTIVE_FOCUS;
    }

    // === Stats ===

    private void logInputStats() {
        if (editor == null) {
            log.warn("logInputStats: editor not yet created");
            return;
        }
        editor.getInputStats(result -> log.info("Input stats: {}", result));
        log.info("SourceView stats: {}", sourceView.getStats());
    }

    // === Auto-refresh for actual DOM view ===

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
        getDisplay().timerExec(0, refreshTimerTask);
    }

    private void stopAutoRefresh() {
        refreshTimerTask = null;
    }

    private void refreshActualDom() {
        if (editor == null || editor.getWebView() == null) {
            log.warn("refreshActualDom: editor or webView is null");
            return;
        }

        log.info("refreshActualDom: requesting outerHTML from browser...");
        editor.getWebView().executeScript("document.documentElement.outerHTML", result -> {
            getDisplay().asyncExec(() -> {
                log.info("refreshActualDom: raw result length = {}", result != null ? result.length() : "null");

                if (result != null) {
                    String html = unescapeJsonString(result);
                    log.info("refreshActualDom: unescaped HTML length = {}", html.length());

                    DOMBatchTree parsedTree = JsoupConverter.convert(html);
                    log.info("refreshActualDom: parsed tree element count = {}, total lines = {}",
                            parsedTree.getAllElements().size(), parsedTree.getTotalLineCount());

                    actualDomView.setTree(parsedTree);
                } else {
                    log.warn("refreshActualDom: result is null");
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

    // === Test text insertion ===

    private static final String TEST_TEXT = "I haven't written programs for money for quite a while now. The last twenty years or so of my working life, I've mostly been — instead of writing — cleaning up other people's Augean stables. Trying to explain elementary things to \"computer scientists\" who have no idea how anything works in reality. And generally drifting with the current, having long understood that explaining errors to other people is, in 99% of cases, impossible. They don't care about correctness. They don't care about efficiency. They don't care about the interests of the people who will actually use the product. The \"customer\" in the business sense is not the user — and the customer has entirely different interests, usually to embezzle the budget.";

    private void insertTestText() {
        if (editor == null || editor.getWebView() == null) {
            log.warn("insertTestText: editor or webView not ready");
            return;
        }

        // Execute JS that calls handleInput with the test text at current selection
        String escapedText = TEST_TEXT.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n");
        String js = """
            (function() {
                const sel = window.getSelection();
                chrome.webview.hostObjects.sync.caretTracker.handleInput(
                    'insertText',
                    '%s',
                    sel.anchorNode?.nodeType,
                    sel.anchorNode?.parentElement?.id,
                    sel.anchorNode?.id,
                    sel.anchorOffset,
                    sel.focusNode?.nodeType,
                    sel.focusNode?.parentElement?.id,
                    sel.focusNode?.id,
                    sel.focusOffset
                );
            })();
            """.formatted(escapedText);

        editor.getWebView().executeScript(js, null);
    }
}
