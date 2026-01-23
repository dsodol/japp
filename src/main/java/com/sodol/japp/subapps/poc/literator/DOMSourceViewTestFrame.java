package com.sodol.japp.subapps.poc.literator;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.BaseElement;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMBatchTree;
import com.sodol.japp.subapps.poc.literator.dom_batch_tree.DOMSourceView;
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
 * Test frame for DOMSourceView selection rendering.
 * Isolates the component for debugging.
 */
public class DOMSourceViewTestFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DOMSourceView sourceView;
    private DOMBatchTree tree;
    private String spanId;

    public DOMSourceViewTestFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "DOMSourceView Test";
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
        setLayout(layout);

        // Toolbar with test buttons
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        toolbar.setLayout(new RowLayout(SWT.HORIZONTAL));

        Button selectNone = new Button(toolbar, SWT.PUSH);
        selectNone.setText("No Selection");
        selectNone.addListener(SWT.Selection, e -> {
            sourceView.setSelection(null, 0, 0);
            log.info("Selection cleared");
        });

        Button selectFirst5 = new Button(toolbar, SWT.PUSH);
        selectFirst5.setText("Select 0-5");
        selectFirst5.addListener(SWT.Selection, e -> {
            sourceView.setSelection(spanId, 0, 5);
            log.info("Selection set: 0-5 on {}", spanId);
        });

        Button selectMiddle = new Button(toolbar, SWT.PUSH);
        selectMiddle.setText("Select 5-10");
        selectMiddle.addListener(SWT.Selection, e -> {
            sourceView.setSelection(spanId, 5, 10);
            log.info("Selection set: 5-10 on {}", spanId);
        });

        Button selectAll = new Button(toolbar, SWT.PUSH);
        selectAll.setText("Select All");
        selectAll.addListener(SWT.Selection, e -> {
            sourceView.setSelection(spanId, 0, 20);
            log.info("Selection set: 0-20 on {}", spanId);
        });

        // The DOMSourceView
        sourceView = new DOMSourceView(this, SWT.BORDER);
        sourceView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Create and populate tree
        createTestTree();
        sourceView.setTree(tree);

        log.info("DOMSourceViewTestFrame created, spanId={}", spanId);
    }

    private void createTestTree() {
        tree = new DOMBatchTree(null, true);  // auto-generate IDs

        BaseElement root = new BaseElement("div");
        root.setId("root");

        BaseElement span = new BaseElement("span");
        span.setTextContent("Hello World Testing");  // 19 chars

        root.addChild(span);
        tree.setRoot(root);

        // Get the auto-generated ID
        spanId = span.getId();
        log.info("Test tree created: root={}, span={}", root.getId(), spanId);
    }
}
