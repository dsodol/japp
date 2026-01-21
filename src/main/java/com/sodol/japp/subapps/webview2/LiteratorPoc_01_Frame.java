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
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ToolBar;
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

        // Toolbar with border
        ToolBar toolbar = new ToolBar(this, SWT.BORDER);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));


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

        webView = new DS_WebView2(leftContainer, SWT.NONE, this::testDOMBatchTree);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Right: Source view
        Composite rightContainer = new Composite(sashForm, SWT.NONE);
        rightContainer.setLayout(new FillLayout());

        sourceView = new DOMSourceView(rightContainer, SWT.BORDER);

        // Set initial weights (60% webview, 40% source)
        sashForm.setWeights(new int[] { 60, 40 });

        log.debug("LiteratorPoc_01_Frame created");
    }

    private void testDOMBatchTree() {
        log.trace("testDOMBatchTree() START");
        tree = new FormattedDOMTree(this::domBatchFlushUpdates);
        sourceView.setTree(tree);

        // Set up caret tracking host object
        caretHost = new DS_HostObject("caretTracker");
        caretHost.addMethod("onCaretMove", args -> {
            String elementId = args.length > 0 && args[0] != null ? args[0].toString() : null;
            int offset = args.length > 1 && args[1] instanceof Number ? ((Number) args[1]).intValue() : 0;
            getDisplay().asyncExec(() -> sourceView.setCaretPosition(elementId, offset));
            return null;
        });
        webView.addHostObjectToScript("caretTracker", caretHost);

        BaseElement editor = tree.createEditor();
        log.trace("Created editor: {}", editor);

        p1 = new BaseElement("p");
        log.trace("Created p1: {}", p1);
        p1.setTextContent("First paragraph");
        log.trace("p1 after setTextContent: textContent='{}'", p1.getTextContent());
        editor.addChild(p1);
        log.trace("p1 after addChild: id={}", p1.getId());

        p2 = new BaseElement("p");
        log.trace("Created p2: {}", p2);
        p2.setTextContent("Second paragraph");
        log.trace("p2 after setTextContent: textContent='{}'", p2.getTextContent());
        editor.addChild(p2);
        log.trace("p2 after addChild: id={}", p2.getId());

        log.info("testDOMBatchTree: loading snapshot");
        String snapshot = tree.getSnapshot();
        log.trace("Snapshot:\n{}", snapshot);
        String html = injectCaretTrackingJS(snapshot);
        webView.navigateToString(html, this::testDOMBatchTree_applyChanges);
        log.trace("testDOMBatchTree() END - waiting for navigation callback");
    }

    private void testDOMBatchTree_applyChanges() {
        log.info("testDOMBatchTree_applyChanges() START");
        log.trace("p1 before modification: id={}, textContent='{}'", p1.getId(), p1.getTextContent());
        log.trace("p2 before modification: id={}", p2.getId());
        log.trace("editor: {}", tree.getEditor());

        p1.setTextContent("First paragraph - MODIFIED");
        log.trace("p1 after setTextContent: textContent='{}'", p1.getTextContent());

        p2.setAttribute("style", "color: red");
        log.trace("p2 after setAttribute");

        BaseElement p3 = new BaseElement("p");
        log.trace("Created p3: {}", p3);
        p3.setTextContent("Third paragraph - ADDED");
        log.trace("p3 after setTextContent: textContent='{}'", p3.getTextContent());

        tree.getEditor().addChild(p3);
        log.trace("p3 after addChild: id={}", p3.getId());

        log.trace("Calling flushUpdates()");
        tree.flushUpdates();
        log.info("testDOMBatchTree_applyChanges() END");
    }

    protected void domBatchFlushUpdates(String js) {
        log.trace("domBatchFlushUpdates() executing JS:\n{}", js);
        webView.executeScript(js, null);
    }

    private String injectCaretTrackingJS(String html) {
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

}
