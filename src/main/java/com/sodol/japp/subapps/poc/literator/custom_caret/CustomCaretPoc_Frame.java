package com.sodol.japp.subapps.poc.literator.custom_caret;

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
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * POC frame for custom caret approach.
 *
 * Tests: no contenteditable, Java controls everything, browser is just a rendering surface.
 *
 * Layout:
 * - Left: CustomCaretEditor (WebView with custom caret)
 * - Middle: empty placeholder
 * - Right: DOMSourceView (shows actual browser DOM)
 */
public class CustomCaretPoc_Frame extends SingletonFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Persistence - sash weights
    @DS_ORM protected int editorWeight = 40;
    @DS_ORM protected int middleWeight = 30;
    @DS_ORM protected int domViewWeight = 30;

    // UI components
    private DS_SashForm mainSash;
    private CustomCaretEditor editor;
    private DOMSourceView domView;

    // Auto-refresh
    private Button autoRefreshCheckbox;
    private Runnable refreshTimerTask;

    // Deferred heavy content creation
    private boolean heavyContentCreated = false;

    public CustomCaretPoc_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Custom Caret POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    // === Persistence ===

    @Override
    public ObjectNode getPersistenceSuffix() {
        if (heavyContentCreated) {
            int[] w = mainSash.getWeights();
            editorWeight = w[0];
            middleWeight = w[1];
            domViewWeight = w[2];
        }
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        if (heavyContentCreated) {
            mainSash.setWeights(new int[]{editorWeight, middleWeight, domViewWeight});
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

        // Toolbar
        Composite toolbarArea = new Composite(this, SWT.BORDER);
        toolbarArea.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.marginHeight = 4;
        rowLayout.marginWidth = 4;
        rowLayout.spacing = 10;
        toolbarArea.setLayout(rowLayout);

        Button logStateButton = new Button(toolbarArea, SWT.PUSH);
        logStateButton.setText("Log State");
        logStateButton.addListener(SWT.Selection, e -> logState());

        Button refreshDomButton = new Button(toolbarArea, SWT.PUSH);
        refreshDomButton.setText("Refresh DOM");
        refreshDomButton.addListener(SWT.Selection, e -> refreshActualDom());

        autoRefreshCheckbox = new Button(toolbarArea, SWT.CHECK);
        autoRefreshCheckbox.setText("Auto-refresh (1s)");
        setupAutoRefresh();

        Button testInsertButton = new Button(toolbarArea, SWT.PUSH);
        testInsertButton.setText("Test Insert 'X'");
        testInsertButton.addListener(SWT.Selection, e -> testInsert());

        // Separator
        Composite separator = new Composite(this, SWT.NONE);
        separator.setBackground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        GridData sepData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sepData.heightHint = 3;
        separator.setLayoutData(sepData);

        // Main sash
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("CustomCaretPoc_Frame lightweight content created");
    }

    private void createHeavyContent() {
        // Left: CustomCaretEditor
        editor = new CustomCaretEditor(mainSash, SWT.BORDER);

        // Middle: empty placeholder
        Composite middle = new Composite(mainSash, SWT.BORDER);
        middle.setLayout(new GridLayout(1, false));
        Label placeholder = new Label(middle, SWT.CENTER);
        placeholder.setText("(model view placeholder)");
        placeholder.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));

        // Right: DOMSourceView
        domView = new DOMSourceView(mainSash, SWT.BORDER);

        // Apply weights
        mainSash.setWeights(new int[]{editorWeight, middleWeight, domViewWeight});

        // Initial DOM refresh after page loads
        getDisplay().timerExec(500, this::refreshActualDom);

        mainSash.layout(true);
        layout(true);

        log.debug("CustomCaretPoc_Frame heavyweight content created");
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
        return state == FrameState.ROUTED_FOREGROUND || state == FrameState.ACTIVE_FOCUS;
    }

    // === Toolbar Actions ===

    private void logState() {
        if (editor == null) {
            log.warn("logState: editor not yet created");
            return;
        }
        log.info("Caret state: elementId={}, offset={}",
                editor.getCaretElementId(), editor.getCaretOffset());
    }

    private void testInsert() {
        if (editor == null) {
            log.warn("testInsert: editor not yet created");
            return;
        }
        editor.insertTextAtCaret("X");
    }

    // === Auto-refresh ===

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
        refreshTimerTask = new AutoRefreshTask();
        getDisplay().timerExec(0, refreshTimerTask);
    }

    private void stopAutoRefresh() {
        refreshTimerTask = null;
    }

    private class AutoRefreshTask implements Runnable {
        @Override
        public void run() {
            if (!isDisposed() && autoRefreshCheckbox.getSelection()) {
                refreshActualDom();
                getDisplay().timerExec(1000, this);
            }
        }
    }

    private void refreshActualDom() {
        if (editor == null || editor.getWebView() == null) {
            log.warn("refreshActualDom: editor or webView is null");
            return;
        }

        editor.getWebView().executeScript("document.documentElement.outerHTML", new DomRefreshCallback());
    }

    private class DomRefreshCallback implements java.util.function.Consumer<String> {
        @Override
        public void accept(String result) {
            getDisplay().asyncExec(new DomRefreshRunnable(result));
        }
    }

    private class DomRefreshRunnable implements Runnable {
        private final String result;

        DomRefreshRunnable(String result) {
            this.result = result;
        }

        @Override
        public void run() {
            if (result != null) {
                String html = unescapeJsonString(result);
                DOMBatchTree parsedTree = JsoupConverter.convert(html);
                domView.setTree(parsedTree);
            }
        }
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
