package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.*;
import com.sodol.dscw.renderers.MarkdownRenderer;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.subapps.file_viewer.FileViewerFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * Table of Contents frame for Markdown files.
 *
 * Displays headings from the currently active Markdown viewer.
 * FileViewerFrame pushes headings to this frame via showTOC().
 * Clicking a heading scrolls the source frame to that section.
 */
public class TOCFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private TOCFrameSettings settings;
    private Tree tree;
    private FileViewerFrame sourceFrame;

    public TOCFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, TOCFrame.class, "singleton");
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
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new TOCFrameSettings());

        setLayout(new FillLayout());

        tree = new Tree(this, SWT.SINGLE | SWT.BORDER);
        tree.addListener(SWT.Selection, e -> onItemSelected());

        // Initial empty state
        clearTOC();

        log.debug("TOCFrame created");
    }

    /**
     * Display headings from a Markdown file.
     * Called by FileViewerFrame.onActivated() when showing a .md file.
     *
     * @param headings List of headings from MarkdownRenderer
     * @param source The FileViewerFrame that owns the content
     */
    public void showTOC(List<MarkdownRenderer.Heading> headings, FileViewerFrame source) {
        if (tree == null || tree.isDisposed()) return;

        this.sourceFrame = source;
        tree.removeAll();

        if (headings == null || headings.isEmpty()) {
            TreeItem item = new TreeItem(tree, SWT.NONE);
            item.setText("(No headings)");
            item.setData(null);
            return;
        }

        for (MarkdownRenderer.Heading h : headings) {
            TreeItem item = new TreeItem(tree, SWT.NONE);
            // Indent based on heading level: h1 = no indent, h2 = "  ", h3 = "    ", etc.
            String indent = "  ".repeat(Math.max(0, h.level - 1));
            item.setText(indent + h.text);
            item.setData(h.id);
        }

        log.trace("TOC updated with {} headings from {}", headings.size(), source.getTitle());
    }

    /**
     * Clear the TOC display.
     * Called when FileViewerFrame shows a non-Markdown file.
     */
    public void clearTOC() {
        if (tree == null || tree.isDisposed()) return;

        sourceFrame = null;
        tree.removeAll();

        TreeItem item = new TreeItem(tree, SWT.NONE);
        item.setText("(No Markdown file active)");
        item.setData(null);

        log.trace("TOC cleared");
    }

    private void onItemSelected() {
        if (tree == null || tree.isDisposed()) return;

        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        Object data = selection[0].getData();
        if (data == null) return; // Placeholder item

        String headingId = (String) data;

        if (sourceFrame != null && !sourceFrame.isDisposed()) {
            // Scroll to heading
            sourceFrame.scrollToHeading(headingId);

            // Activate the source frame
            this.getApp().getFrameManager().showAndActivate(sourceFrame.getId());

            log.trace("TOC navigated to heading: {}", headingId);
        }
    }

    /**
     * Select a heading in the TOC by ID.
     * Called when user Ctrl+Clicks in the Markdown viewer.
     */
    public void selectHeading(String headingId) {
        if (tree == null || tree.isDisposed() || headingId == null) return;

        for (TreeItem item : tree.getItems()) {
            if (headingId.equals(item.getData())) {
                tree.setSelection(item);
                tree.showSelection();
                log.trace("TOC synced to heading: {}", headingId);
                return;
            }
        }
    }
}
