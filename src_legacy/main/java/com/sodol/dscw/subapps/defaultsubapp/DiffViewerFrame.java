package com.sodol.dscw.subapps.defaultsubapp;

import com.github.difflib.DiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.DeltaType;
import com.github.difflib.patch.Patch;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.swt.DS_SashForm;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.LineStyleEvent;
import org.eclipse.swt.custom.LineStyleListener;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Side-by-side diff viewer frame.
 *
 * <p>Displays two files with diff highlighting:
 * <ul>
 *   <li>Red background — deleted lines (left only)</li>
 *   <li>Green background — added lines (right only)</li>
 *   <li>Yellow background — changed lines</li>
 * </ul>
 *
 * <p>Uses java-diff-utils library for diff computation.
 */
public class DiffViewerFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DiffViewerFrameSettings settings;

    // UI components
    private DS_SashForm sashForm;
    private DiffPane leftPane;
    private DiffPane rightPane;

    // State
    private Path leftPath;
    private Path rightPath;
    private List<String> leftLines = new ArrayList<>();
    private List<String> rightLines = new ArrayList<>();

    // Diff result: for each display row, indicates the operation
    private List<DiffRowInfo> diffRows = new ArrayList<>();

    // Colors (disposed with display)
    private Color deletedBg;
    private Color addedBg;
    private Color changedBg;
    private Color placeholderBg;

    // Scroll sync flag
    private boolean syncing = false;

    public DiffViewerFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, DiffViewerFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "Diff Viewer";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new DiffViewerFrameSettings());

        // Initialize colors
        Display display = getDisplay();
        deletedBg = new Color(display, 255, 200, 200);    // Light red
        addedBg = new Color(display, 200, 255, 200);      // Light green
        changedBg = new Color(display, 255, 255, 180);    // Light yellow
        placeholderBg = new Color(display, 230, 230, 230); // Light gray

        setLayout(new GridLayout(1, false));

        // Horizontal split
        sashForm = new DS_SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Create panes
        leftPane = new DiffPane(sashForm, true);
        rightPane = new DiffPane(sashForm, false);

        // Set weights from settings
        sashForm.setWeights(new int[]{settings.getSashWeight1(), settings.getSashWeight2()});

        // Setup synchronized scrolling
        setupScrollSync();

        // Set tab icon
        setTabIcon(getApp().getIconCache().get(IconCache.DIFF_VIEWER));

        // Restore previous files if any
        if (!settings.getLeftPath().isEmpty()) {
            setLeftFile(Path.of(settings.getLeftPath()));
        }
        if (!settings.getRightPath().isEmpty()) {
            setRightFile(Path.of(settings.getRightPath()));
        }

        // Dispose colors when frame is disposed
        addDisposeListener(e -> {
            if (deletedBg != null && !deletedBg.isDisposed()) deletedBg.dispose();
            if (addedBg != null && !addedBg.isDisposed()) addedBg.dispose();
            if (changedBg != null && !changedBg.isDisposed()) changedBg.dispose();
            if (placeholderBg != null && !placeholderBg.isDisposed()) placeholderBg.dispose();
        });

        log.info("DiffViewerFrame created");
    }

    @Override
    public void saveInnerUISettings() {
        if (sashForm != null && !sashForm.isDisposed()) {
            int[] weights = sashForm.getWeights();
            if (weights.length == 2) {
                settings.setSashWeight1(weights[0]);
                settings.setSashWeight2(weights[1]);
            }
        }
        if (leftPath != null) {
            settings.setLeftPath(leftPath.toString());
        }
        if (rightPath != null) {
            settings.setRightPath(rightPath.toString());
        }
        AppSettings2.save(settings);
    }

    @Override
    public void onGlobalFontChanged(Font font) {
        if (leftPane != null) leftPane.setFont(font);
        if (rightPane != null) rightPane.setFont(font);
    }

    // =========================================================================
    // File Loading
    // =========================================================================

    public void setLeftFile(Path path) {
        if (path == null || !Files.exists(path) || Files.isDirectory(path)) {
            log.warn("Invalid left file path: {}", path);
            return;
        }
        leftPath = path;
        leftPane.setPath(path);
        try {
            leftLines = Files.readAllLines(path, StandardCharsets.UTF_8);
            log.debug("Loaded left file: {} ({} lines)", path, leftLines.size());
        } catch (IOException e) {
            log.error("Failed to read left file: {}", path, e);
            leftLines = List.of("[Error reading file: " + e.getMessage() + "]");
        }
        computeAndRenderDiff();
    }

    public void setRightFile(Path path) {
        if (path == null || !Files.exists(path) || Files.isDirectory(path)) {
            log.warn("Invalid right file path: {}", path);
            return;
        }
        rightPath = path;
        rightPane.setPath(path);
        try {
            rightLines = Files.readAllLines(path, StandardCharsets.UTF_8);
            log.debug("Loaded right file: {} ({} lines)", path, rightLines.size());
        } catch (IOException e) {
            log.error("Failed to read right file: {}", path, e);
            rightLines = List.of("[Error reading file: " + e.getMessage() + "]");
        }
        computeAndRenderDiff();
    }

    // =========================================================================
    // Diff Computation
    // =========================================================================

    private void computeAndRenderDiff() {
        if (leftLines.isEmpty() && rightLines.isEmpty()) {
            return;
        }

        diffRows.clear();

        if (leftLines.isEmpty() || rightLines.isEmpty()) {
            // One side empty - all lines are additions or deletions
            if (leftLines.isEmpty()) {
                for (int i = 0; i < rightLines.size(); i++) {
                    diffRows.add(new DiffRowInfo(DiffOp.ADDED, null, rightLines.get(i)));
                }
            } else {
                for (int i = 0; i < leftLines.size(); i++) {
                    diffRows.add(new DiffRowInfo(DiffOp.DELETED, leftLines.get(i), null));
                }
            }
        } else {
            // Compute diff using java-diff-utils
            Patch<String> patch = DiffUtils.diff(leftLines, rightLines);
            buildDiffRows(patch);
        }

        renderDiff();
        log.debug("Diff computed: {} rows", diffRows.size());
    }

    private void buildDiffRows(Patch<String> patch) {
        int leftIdx = 0;
        int rightIdx = 0;

        List<AbstractDelta<String>> deltas = patch.getDeltas();

        for (AbstractDelta<String> delta : deltas) {
            int origPos = delta.getSource().getPosition();
            int revisedPos = delta.getTarget().getPosition();

            // Add equal lines before this delta
            while (leftIdx < origPos && rightIdx < revisedPos) {
                diffRows.add(new DiffRowInfo(DiffOp.EQUAL, leftLines.get(leftIdx), rightLines.get(rightIdx)));
                leftIdx++;
                rightIdx++;
            }

            // Process the delta
            List<String> origLines = delta.getSource().getLines();
            List<String> revisedLines = delta.getTarget().getLines();

            if (delta.getType() == DeltaType.DELETE) {
                for (String line : origLines) {
                    diffRows.add(new DiffRowInfo(DiffOp.DELETED, line, null));
                }
            } else if (delta.getType() == DeltaType.INSERT) {
                for (String line : revisedLines) {
                    diffRows.add(new DiffRowInfo(DiffOp.ADDED, null, line));
                }
            } else if (delta.getType() == DeltaType.CHANGE) {
                // Pair up changed lines, then handle extras
                int maxLen = Math.max(origLines.size(), revisedLines.size());
                for (int i = 0; i < maxLen; i++) {
                    String origLine = i < origLines.size() ? origLines.get(i) : null;
                    String revisedLine = i < revisedLines.size() ? revisedLines.get(i) : null;
                    if (origLine != null && revisedLine != null) {
                        diffRows.add(new DiffRowInfo(DiffOp.CHANGED, origLine, revisedLine));
                    } else if (origLine != null) {
                        diffRows.add(new DiffRowInfo(DiffOp.DELETED, origLine, null));
                    } else {
                        diffRows.add(new DiffRowInfo(DiffOp.ADDED, null, revisedLine));
                    }
                }
            }

            leftIdx = origPos + origLines.size();
            rightIdx = revisedPos + revisedLines.size();
        }

        // Add remaining equal lines
        while (leftIdx < leftLines.size() && rightIdx < rightLines.size()) {
            diffRows.add(new DiffRowInfo(DiffOp.EQUAL, leftLines.get(leftIdx), rightLines.get(rightIdx)));
            leftIdx++;
            rightIdx++;
        }
    }

    private void renderDiff() {
        StringBuilder leftText = new StringBuilder();
        StringBuilder rightText = new StringBuilder();

        for (DiffRowInfo row : diffRows) {
            leftText.append(row.leftText != null ? row.leftText : "").append("\n");
            rightText.append(row.rightText != null ? row.rightText : "").append("\n");
        }

        // Remove trailing newline
        if (!leftText.isEmpty()) leftText.setLength(leftText.length() - 1);
        if (!rightText.isEmpty()) rightText.setLength(rightText.length() - 1);

        leftPane.setText(leftText.toString());
        rightPane.setText(rightText.toString());
    }

    // =========================================================================
    // Synchronized Scrolling
    // =========================================================================

    private void setupScrollSync() {
        StyledText leftSt = leftPane.getTextWidget();
        StyledText rightSt = rightPane.getTextWidget();

        leftSt.getVerticalBar().addListener(SWT.Selection, e -> {
            if (!syncing) {
                syncing = true;
                rightSt.setTopIndex(leftSt.getTopIndex());
                syncing = false;
            }
        });

        rightSt.getVerticalBar().addListener(SWT.Selection, e -> {
            if (!syncing) {
                syncing = true;
                leftSt.setTopIndex(rightSt.getTopIndex());
                syncing = false;
            }
        });

        // Also sync on mouse wheel
        leftSt.addListener(SWT.MouseVerticalWheel, e -> {
            getDisplay().asyncExec(() -> {
                if (!syncing && !rightSt.isDisposed()) {
                    syncing = true;
                    rightSt.setTopIndex(leftSt.getTopIndex());
                    syncing = false;
                }
            });
        });

        rightSt.addListener(SWT.MouseVerticalWheel, e -> {
            getDisplay().asyncExec(() -> {
                if (!syncing && !leftSt.isDisposed()) {
                    syncing = true;
                    leftSt.setTopIndex(rightSt.getTopIndex());
                    syncing = false;
                }
            });
        });
    }

    // =========================================================================
    // Inner Classes
    // =========================================================================

    private enum DiffOp {
        EQUAL, ADDED, DELETED, CHANGED
    }

    private record DiffRowInfo(DiffOp op, String leftText, String rightText) {}

    /**
     * One side of the diff viewer: toolbar + text area.
     */
    private class DiffPane extends Composite {
        private final boolean isLeft;
        private Label pathLabel;
        private StyledText textWidget;

        DiffPane(Composite parent, boolean isLeft) {
            super(parent, SWT.NONE);
            this.isLeft = isLeft;
            createUI();
        }

        private void createUI() {
            setLayout(new GridLayout(1, false));

            // Toolbar row
            Composite toolbar = new Composite(this, SWT.NONE);
            toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            GridLayout toolbarLayout = new GridLayout(3, false);
            toolbarLayout.marginHeight = 2;
            toolbarLayout.marginWidth = 2;
            toolbar.setLayout(toolbarLayout);

            // Choose file button
            Button chooseBtn = new Button(toolbar, SWT.PUSH);
            chooseBtn.setToolTipText("Choose file...");
            chooseBtn.setImage(getApp().getIconCache().get(IconCache.FOLDER_OPEN));
            chooseBtn.addListener(SWT.Selection, e -> chooseFile());

            // Use selection button
            Button useSelBtn = new Button(toolbar, SWT.PUSH);
            useSelBtn.setToolTipText("Use file browser selection");
            useSelBtn.setImage(getApp().getIconCache().get(IconCache.CHEVRON_LEFT));
            useSelBtn.addListener(SWT.Selection, e -> useFileBrowserSelection());

            // Path label
            pathLabel = new Label(toolbar, SWT.NONE);
            pathLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            pathLabel.setText(isLeft ? "(no file)" : "(no file)");

            // Text area
            textWidget = new StyledText(this, SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
            textWidget.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            textWidget.setFont(getApp().getAppFont());

            // Line style listener for coloring
            textWidget.addLineStyleListener(this::styleLine);
        }

        private void styleLine(LineStyleEvent event) {
            int lineIndex = textWidget.getLineAtOffset(event.lineOffset);
            if (lineIndex >= diffRows.size()) return;

            DiffRowInfo row = diffRows.get(lineIndex);
            Color bg = null;

            switch (row.op) {
                case DELETED:
                    bg = isLeft ? deletedBg : placeholderBg;
                    break;
                case ADDED:
                    bg = isLeft ? placeholderBg : addedBg;
                    break;
                case CHANGED:
                    bg = changedBg;
                    break;
                case EQUAL:
                default:
                    break;
            }

            if (bg != null) {
                StyleRange sr = new StyleRange();
                sr.start = event.lineOffset;
                sr.length = event.lineText.length();
                sr.background = bg;
                event.styles = new StyleRange[]{sr};
            }
        }

        private void chooseFile() {
            FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
            dialog.setText(isLeft ? "Choose Left File" : "Choose Right File");
            String result = dialog.open();
            if (result != null) {
                Path path = Path.of(result);
                if (isLeft) {
                    setLeftFile(path);
                } else {
                    setRightFile(path);
                }
            }
        }

        private void useFileBrowserSelection() {
            // Get selected file from FileBrowser2Frame via DefaultSubapp
            DefaultSubapp subapp = (DefaultSubapp) ownerSubapp;
            FileBrowser2Frame fb = subapp.fileBrowserFrame;
            if (fb != null) {
                java.io.File selected = fb.getSelectedFile();
                if (selected != null && selected.isFile()) {
                    Path selectedPath = selected.toPath();
                    if (isLeft) {
                        setLeftFile(selectedPath);
                    } else {
                        setRightFile(selectedPath);
                    }
                    return;
                }
            }
            log.debug("No valid file selected in file browser");
        }

        void setPath(Path path) {
            if (path != null) {
                pathLabel.setText(path.getFileName().toString());
                pathLabel.setToolTipText(path.toString());
            } else {
                pathLabel.setText("(no file)");
                pathLabel.setToolTipText(null);
            }
            pathLabel.getParent().layout();
        }

        void setText(String text) {
            textWidget.setText(text);
        }

        public void setFont(Font font) {
            if (textWidget != null && !textWidget.isDisposed()) {
                textWidget.setFont(font);
            }
        }

        StyledText getTextWidget() {
            return textWidget;
        }
    }
}
