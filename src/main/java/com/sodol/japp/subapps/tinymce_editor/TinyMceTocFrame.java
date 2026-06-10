package com.sodol.japp.subapps.tinymce_editor;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;

import java.util.List;

public class TinyMceTocFrame extends SingletonFrame {

    private final TinyMceEditorSubapp subapp;
    private Label statusLabel;
    private Tree tree;
    private TinyMceEditorFrame registered;

    public TinyMceTocFrame(TinyMceEditorSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "TOC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.LEFT_LOWER;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        Composite header = new Composite(this, SWT.NONE);
        header.setLayout(new GridLayout(2, false));
        header.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        statusLabel = new Label(header, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("No active TMC document.");

        Button refreshBtn = new Button(header, SWT.PUSH);
        refreshBtn.setText("Refresh");
        refreshBtn.addListener(SWT.Selection, e -> {
            if (registered != null && !registered.isDisposed()) {
                registered.updateTOC(this);
            } else {
                showEmpty("No active TMC document.");
            }
        });

        tree = new Tree(this, SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        tree.addListener(SWT.Selection, e -> onTreeSelect());
    }

    public void register(TinyMceEditorFrame editor) {
        if (editor == null) return;
        registered = editor;
        editor.updateTOC(this);
    }

    public void deregister(TinyMceEditorFrame editor) {
        if (registered == editor) {
            registered = null;
            showEmpty("No active TMC document.");
        }
    }

    /** The currently registered (active) editor, or null if none/disposed. */
    public TinyMceEditorFrame getRegisteredEditor() {
        return registered != null && !registered.isDisposed() ? registered : null;
    }

    public void refreshFor(TinyMceEditorFrame editor) {
        if (registered == editor) {
            editor.updateTOC(this);
        }
    }

    public void setEntries(String sourceTitle, List<TocEntry> entries) {
        if (tree == null || tree.isDisposed()) return;
        tree.removeAll();
        statusLabel.setText(sourceTitle == null ? "" : sourceTitle);

        TreeItem[] stack = new TreeItem[7];
        for (TocEntry e : entries) {
            int level = Math.max(2, Math.min(6, e.level()));
            TreeItem parent = null;
            for (int i = level - 1; i >= 2; i--) {
                if (stack[i] != null) {
                    parent = stack[i];
                    break;
                }
            }
            TreeItem item = parent == null
                    ? new TreeItem(tree, SWT.NONE)
                    : new TreeItem(parent, SWT.NONE);
            item.setText(e.text());
            item.setData(e.index());
            stack[level] = item;
            for (int i = level + 1; i < stack.length; i++) stack[i] = null;
        }
        for (TreeItem top : tree.getItems()) expandAll(top);
    }

    public void showEmpty(String reason) {
        if (tree == null || tree.isDisposed()) return;
        tree.removeAll();
        statusLabel.setText(reason);
    }

    private void expandAll(TreeItem item) {
        item.setExpanded(true);
        for (TreeItem child : item.getItems()) expandAll(child);
    }

    private void onTreeSelect() {
        TreeItem[] sel = tree.getSelection();
        if (sel.length == 0) return;
        Object data = sel[0].getData();
        if (!(data instanceof Integer index)) return;
        if (registered == null || registered.isDisposed()) return;
        registered.scrollToHeading(index);
    }
}
