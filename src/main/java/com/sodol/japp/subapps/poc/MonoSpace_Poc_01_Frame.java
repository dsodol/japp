package com.sodol.japp.subapps.poc;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.MonoSpaceFontTextRenderer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Test frame for MonoCanvas component.
 * Loads a markdown file from docs/ and displays it using MonoCanvas.
 */
public class MonoSpace_Poc_01_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path TEST_FILE = Path.of("docs/japp_developer_guide.md");

    private TestMonoSpaceFontTextRenderer monoCanvas;
    private Label infoLabel;
    private List<String> lines = new ArrayList<>();
    private int maxLineLength = 0;

    public MonoSpace_Poc_01_Frame(Subapp owner) {
        super(owner);
        loadTestFile();
        createContent();
    }

    @Override
    public String getTitle() {
        return "MonoCanvas POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        // Toolbar
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayout(new GridLayout(6, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button gutterBtn = new Button(toolbar, SWT.CHECK);
        gutterBtn.setText("Gutter");
        gutterBtn.setSelection(true);
        gutterBtn.addListener(SWT.Selection, e -> {
            monoCanvas.setGutterVisible(gutterBtn.getSelection());
        });

        Button gridBtn = new Button(toolbar, SWT.CHECK);
        gridBtn.setText("Grid");
        gridBtn.setSelection(false);
        gridBtn.addListener(SWT.Selection, e -> {
            monoCanvas.setGridVisible(gridBtn.getSelection());
        });

        Button refreshBtn = new Button(toolbar, SWT.PUSH);
        refreshBtn.setText("Refresh");
        refreshBtn.addListener(SWT.Selection, e -> monoCanvas.redraw());

        Button reloadBtn = new Button(toolbar, SWT.PUSH);
        reloadBtn.setText("Reload File");
        reloadBtn.addListener(SWT.Selection, e -> {
            loadTestFile();
            monoCanvas.setContentSize(maxLineLength, lines.size());
            monoCanvas.redraw();
            updateInfo();
        });

        infoLabel = new Label(toolbar, SWT.NONE);
        infoLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // MonoCanvas
        monoCanvas = new TestMonoSpaceFontTextRenderer(this, SWT.BORDER);
        monoCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        monoCanvas.setFontData(new FontData("Consolas", 11, SWT.NORMAL));
        monoCanvas.setContentSize(maxLineLength, lines.size());
        monoCanvas.setGutterVisible(true);
        monoCanvas.setGridVisible(false);
        monoCanvas.setCaretEnabled(true);

        // Mouse click to position caret
        monoCanvas.addListener(SWT.MouseDown, this::onMouseDown);

        // Keyboard for caret movement
        monoCanvas.addListener(SWT.KeyDown, this::onKeyDown);

        updateInfo();
        log.info("MonoSpace_Poc_01_Frame created, loaded {} lines", lines.size());
    }

    private void loadTestFile() {
        lines.clear();
        maxLineLength = 0;

        try {
            if (Files.exists(TEST_FILE)) {
                lines = new ArrayList<>(Files.readAllLines(TEST_FILE));
                for (String line : lines) {
                    if (line.length() > maxLineLength) {
                        maxLineLength = line.length();
                    }
                }
                log.info("Loaded {} lines from {}", lines.size(), TEST_FILE);
            } else {
                lines.add("File not found: " + TEST_FILE.toAbsolutePath());
                maxLineLength = lines.get(0).length();
                log.warn("Test file not found: {}", TEST_FILE.toAbsolutePath());
            }
        } catch (IOException e) {
            lines.add("Error loading file: " + e.getMessage());
            maxLineLength = lines.get(0).length();
            log.error("Error loading test file", e);
        }
    }

    private void updateInfo() {
        String info = String.format("Lines: %d, Max width: %d, Char: %dx%d, Caret: %d,%d",
                lines.size(), maxLineLength,
                monoCanvas.getCharWidth(), monoCanvas.getLineHeight(),
                monoCanvas.getCaretCol(), monoCanvas.getCaretRow());
        infoLabel.setText(info);
    }

    private void onMouseDown(org.eclipse.swt.widgets.Event e) {
        int charWidth = monoCanvas.getCharWidth();
        int lineHeight = monoCanvas.getLineHeight();
        if (charWidth == 0 || lineHeight == 0) return;

        // Calculate gutter width (same logic as MonoCanvas)
        int gutterColumns = monoCanvas.isGutterVisible()
                ? String.valueOf(lines.size()).length() + 1
                : 0;
        int gutterWidth = gutterColumns * charWidth;

        // Convert click to content coordinates
        int clickX = e.x - gutterWidth;
        if (clickX < 0) return;  // clicked in gutter

        int col = monoCanvas.getFirstVisibleColumn() + clickX / charWidth;
        int row = monoCanvas.getFirstVisibleRow() + e.y / lineHeight;

        // Clamp to valid range
        row = Math.max(0, Math.min(row, lines.size() - 1));
        int lineLen = lines.get(row).length();
        col = Math.max(0, Math.min(col, lineLen));

        monoCanvas.setCaretPosition(col, row);
        monoCanvas.setFocus();
        updateInfo();
    }

    private void onKeyDown(org.eclipse.swt.widgets.Event e) {
        int col = monoCanvas.getCaretCol();
        int row = monoCanvas.getCaretRow();

        switch (e.keyCode) {
            case SWT.ARROW_LEFT -> {
                if (col > 0) {
                    col--;
                } else if (row > 0) {
                    row--;
                    col = lines.get(row).length();
                }
            }
            case SWT.ARROW_RIGHT -> {
                int lineLen = lines.get(row).length();
                if (col < lineLen) {
                    col++;
                } else if (row < lines.size() - 1) {
                    row++;
                    col = 0;
                }
            }
            case SWT.ARROW_UP -> {
                if (row > 0) {
                    row--;
                    col = Math.min(col, lines.get(row).length());
                }
            }
            case SWT.ARROW_DOWN -> {
                if (row < lines.size() - 1) {
                    row++;
                    col = Math.min(col, lines.get(row).length());
                }
            }
            case SWT.HOME -> col = 0;
            case SWT.END -> col = lines.get(row).length();
            case SWT.PAGE_UP -> {
                int visibleRows = monoCanvas.getVisibleRows();
                row = Math.max(0, row - visibleRows);
                col = Math.min(col, lines.get(row).length());
            }
            case SWT.PAGE_DOWN -> {
                int visibleRows = monoCanvas.getVisibleRows();
                row = Math.min(lines.size() - 1, row + visibleRows);
                col = Math.min(col, lines.get(row).length());
            }
            default -> {
                return;  // don't update caret for other keys
            }
        }

        monoCanvas.setCaretPosition(col, row);
        monoCanvas.ensureVisible(row, col);
        updateInfo();
    }

    /**
     * Inner class extending MonoCanvas to draw our content.
     */
    private class TestMonoSpaceFontTextRenderer extends MonoSpaceFontTextRenderer {
        private final Color fgColor;
        private final Color bgColor;

        public TestMonoSpaceFontTextRenderer(Composite parent, int style) {
            super(parent, style);
            fgColor = getDisplay().getSystemColor(SWT.COLOR_BLACK);
            bgColor = getDisplay().getSystemColor(SWT.COLOR_WHITE);
            setBackgroundColor(bgColor);
        }

        @Override
        protected void paint(Event event) {
            super.paint(event);  // setup + background, gutter, grid

            int firstRow = getFirstVisibleRow();
            int lastRow = Math.min(getLastVisibleRow(), lines.size() - 1);
            int firstCol = getFirstVisibleColumn();
            int lastCol = getLastVisibleColumn();

            for (int row = firstRow; row <= lastRow; row++) {
                String line = lines.get(row);
                int lineLen = line.length();

                for (int col = firstCol; col <= lastCol && col < lineLen; col++) {
                    drawChar(col, row, line.charAt(col), fgColor, null);
                }
            }

            drawCaret();  // caret on top of content
        }
    }
}
