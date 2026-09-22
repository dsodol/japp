package com.sodol.japp.subapps.tinymce_editor;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TinyMceTocFrame extends SingletonFrame {

    private static final int MIN_LEVEL = 2;
    private static final int MAX_LEVEL = 6;

    private final TinyMceEditorSubapp subapp;
    private Label statusLabel;
    private Text searchText;
    private Tree tree;
    private TinyMceEditorFrame registered;

    /** Model retained so the tree can be rebuilt for filtering without re-querying the editor. */
    private List<TocEntry> lastEntries = List.of();
    private String lastSourceTitle = "";
    private String filterText = "";

    /**
     * Nodes the user folded, by {@link #itemKey}. Collapsed nodes are tracked rather than
     * expanded ones so a heading seen for the first time defaults to expanded, which is how the
     * tree has always arrived.
     */
    private final Set<String> collapsedKeys = new HashSet<>();

    public TinyMceTocFrame(TinyMceEditorSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "TMC TOC";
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
        header.setLayout(new GridLayout(4, false));
        header.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        statusLabel = new Label(header, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("No active TMC document.");

        Button collapseBtn = new Button(header, SWT.PUSH);
        collapseBtn.setText("Collapse All");
        collapseBtn.addListener(SWT.Selection, e -> setAllExpanded(false));

        Button expandBtn = new Button(header, SWT.PUSH);
        expandBtn.setText("Expand All");
        expandBtn.addListener(SWT.Selection, e -> setAllExpanded(true));

        Button refreshBtn = new Button(header, SWT.PUSH);
        refreshBtn.setText("Refresh");
        refreshBtn.addListener(SWT.Selection, e -> {
            if (registered != null && !registered.isDisposed()) {
                registered.updateTOC(this);
            } else {
                showEmpty("No active TMC document.");
            }
        });

        searchText = new Text(header, SWT.SEARCH | SWT.ICON_CANCEL | SWT.BORDER);
        searchText.setMessage("Quick search");
        GridData searchData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        searchData.horizontalSpan = 4;
        searchText.setLayoutData(searchData);
        searchText.addListener(SWT.Modify, e -> {
            filterText = searchText.getText();
            rebuildTree();
        });

        tree = new Tree(this, SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        tree.addListener(SWT.Selection, e -> onTreeSelect());
        // Remember what the user folds. The tree is rebuilt whenever the editor pushes new
        // entries (saving the document does that), and the folds have to survive it.
        tree.addListener(SWT.Expand, e -> {
            if (e.item instanceof TreeItem item) collapsedKeys.remove(itemKey(item));
        });
        tree.addListener(SWT.Collapse, e -> {
            if (e.item instanceof TreeItem item) collapsedKeys.add(itemKey(item));
        });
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
        lastEntries = entries == null ? List.of() : List.copyOf(entries);
        lastSourceTitle = sourceTitle == null ? "" : sourceTitle;
        rebuildTree();
    }

    public void showEmpty(String reason) {
        lastEntries = List.of();
        lastSourceTitle = reason;
        if (tree == null || tree.isDisposed()) return;
        tree.removeAll();
        statusLabel.setText(reason);
    }

    /** Rebuilds the tree from the retained model, applying the current quick-search filter. */
    private void rebuildTree() {
        if (tree == null || tree.isDisposed()) return;

        List<TocEntry> visible = visibleEntries();

        // A filter reveals every match; unfiltered, folded nodes stay folded.
        boolean filtering = !filterText.trim().isEmpty();
        tree.setRedraw(false);
        tree.removeAll();
        buildItems(visible);
        for (TreeItem top : tree.getItems()) restoreExpansion(top, filtering);
        tree.setRedraw(true);

        if (!lastEntries.isEmpty()) {
            updateStatus(visible.size());
        }
    }

    /**
     * Entries matching the filter, plus the ancestors of each match so the hierarchy stays
     * readable. An empty filter passes everything through.
     */
    private List<TocEntry> visibleEntries() {
        String needle = filterText.trim().toLowerCase();
        if (needle.isEmpty()) return lastEntries;

        boolean[] keep = new boolean[lastEntries.size()];
        int[] ancestorAt = new int[MAX_LEVEL + 1];
        Arrays.fill(ancestorAt, -1);

        for (int i = 0; i < lastEntries.size(); i++) {
            TocEntry e = lastEntries.get(i);
            int level = clampLevel(e.level());

            ancestorAt[level] = i;
            for (int j = level + 1; j < ancestorAt.length; j++) ancestorAt[j] = -1;

            String text = e.text() == null ? "" : e.text();
            if (text.toLowerCase().contains(needle)) {
                keep[i] = true;
                for (int j = MIN_LEVEL; j < level; j++) {
                    if (ancestorAt[j] >= 0) keep[ancestorAt[j]] = true;
                }
            }
        }

        List<TocEntry> out = new ArrayList<>();
        for (int i = 0; i < keep.length; i++) {
            if (keep[i]) out.add(lastEntries.get(i));
        }
        return out;
    }

    private void buildItems(List<TocEntry> entries) {
        TreeItem[] stack = new TreeItem[MAX_LEVEL + 1];
        for (TocEntry e : entries) {
            int level = clampLevel(e.level());
            TreeItem parent = null;
            for (int i = level - 1; i >= MIN_LEVEL; i--) {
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
    }

    private void updateStatus(int visibleCount) {
        String status = lastSourceTitle;
        if (!filterText.trim().isEmpty()) {
            status = status + "  [" + visibleCount + " of " + lastEntries.size() + "]";
        }
        statusLabel.setText(status);
    }

    private void setAllExpanded(boolean expanded) {
        if (tree == null || tree.isDisposed()) return;
        tree.setRedraw(false);
        for (TreeItem top : tree.getItems()) setExpanded(top, expanded);
        tree.setRedraw(true);
    }

    /**
     * Expand or fold a whole subtree and record it. SWT does not raise Expand/Collapse for a
     * programmatic {@code setExpanded}, so the buttons have to keep {@link #collapsedKeys} in
     * step themselves.
     */
    private void setExpanded(TreeItem item, boolean expanded) {
        if (item.getItemCount() == 0) return;  // leaf: nothing to fold or remember
        item.setExpanded(expanded);
        if (expanded) {
            collapsedKeys.remove(itemKey(item));
        } else {
            collapsedKeys.add(itemKey(item));
        }
        for (TreeItem child : item.getItems()) setExpanded(child, expanded);
    }

    /** Apply remembered folds to a freshly built subtree, without recording anything. */
    private void restoreExpansion(TreeItem item, boolean expandEverything) {
        if (item.getItemCount() == 0) return;
        item.setExpanded(expandEverything || !collapsedKeys.contains(itemKey(item)));
        for (TreeItem child : item.getItems()) restoreExpansion(child, expandEverything);
    }

    /**
     * Identity of a node across rebuilds: its heading text preceded by those of its ancestors.
     * TocEntry.index cannot serve, because editing the document shifts the indexes of every
     * later heading and the folds would land on the wrong nodes. A heading holds no newline,
     * so it separates the parts.
     */
    private String itemKey(TreeItem item) {
        StringBuilder key = new StringBuilder();
        for (TreeItem step = item; step != null; step = step.getParentItem()) {
            if (key.length() > 0) key.insert(0, '\n');
            key.insert(0, step.getText());
        }
        return key.toString();
    }

    private int clampLevel(int level) {
        return Math.max(MIN_LEVEL, Math.min(MAX_LEVEL, level));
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
