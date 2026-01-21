package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.webview2.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.webview2.dom_batch_tree.DOMBatchTree;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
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

    private DOMBatchTree tree;
    private BaseElement p1;
    private BaseElement p2;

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

        // Container with 10px margin for DS_WebView2
        Composite container = new Composite(this, SWT.NONE);
        GridLayout containerLayout = new GridLayout(1, false);
        containerLayout.marginWidth = 10;
        containerLayout.marginHeight = 10;
        container.setLayout(containerLayout);
        container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // DS_WebView2 control (borderless)
        webView = new DS_WebView2(container, SWT.NONE, this::testDOMBatchTree);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("LiteratorPoc_01_Frame created");
    }

    private void testDOMBatchTree() {
        tree = new DOMBatchTree(this::domBatchFlushUpdates);
        BaseElement editor = tree.createEditor();

        p1 = new BaseElement("p");
        p1.setTextContent("First paragraph");
        editor.addChild(p1);

        p2 = new BaseElement("p");
        p2.setTextContent("Second paragraph");
        editor.addChild(p2);

        log.info("testDOMBatchTree: loading snapshot");
        webView.navigateToString(tree.getSnapshot(), this::testDOMBatchTree_applyChanges);
    }

    private void testDOMBatchTree_applyChanges() {
        log.info("testDOMBatchTree_applyChanges: modifying tree");

        p1.setTextContent("First paragraph - MODIFIED");
        p2.setAttribute("style", "color: red");

        BaseElement p3 = new BaseElement("p");
        p3.setTextContent("Third paragraph - ADDED");
        tree.getEditor().addChild(p3);

        tree.flushUpdates();
    }

    protected void domBatchFlushUpdates(String js) {
        webView.executeScript(js, null);
    }

}
