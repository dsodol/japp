package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * POC frame demonstrating DSHTML rendering pipeline.
 * Loads HTML or Markdown files and renders them using custom canvas.
 */
public class DshtmlEditorPoc_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DshtmlCanvas canvas;
    private TextMeasurer measurer;
    private WordWrapper wrapper;
    private LayoutEngine layout;
    private DshtmlParser parser;
    private MarkdownConverter mdConverter;

    private Label statusLabel;
    private int lastLayoutWidth = -1;  // Track width to avoid unnecessary relayout

    // Sample DSHTML for testing (4 lines)
    private static final String SAMPLE_DSHTML = """
        <!DOCTYPE html>
        <html xmlns="http://www.w3.org/1999/xhtml">
        <head>
          <style>
            body { font-family: Segoe UI; font-size: 14px; }
            h1 { font-size: 24px; }
            h2 { font-size: 20px; }
          </style>
        </head>
        <body>
          <h1><span>DSHTML Renderer POC</span></h1>
          <p><span>This is a proof-of-concept. </span><b><span>Bold</span></b><span> and </span><i><span>italic</span></i><span> supported.</span></p>
          <h2><span>Features</span></h2>
          <p><span>The pipeline transforms DSHTML through several stages.</span></p>
        </body>
        </html>
        """;

    public DshtmlEditorPoc_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "DSHTML Renderer POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        // Toolbar
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayout(new GridLayout(6, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button loadHtmlBtn = new Button(toolbar, SWT.PUSH);
        loadHtmlBtn.setText("Load HTML");
        loadHtmlBtn.addListener(SWT.Selection, e -> loadHtmlFile());

        Button loadMdBtn = new Button(toolbar, SWT.PUSH);
        loadMdBtn.setText("Load MD");
        loadMdBtn.addListener(SWT.Selection, e -> loadMarkdownFile());

        Button sampleBtn = new Button(toolbar, SWT.PUSH);
        sampleBtn.setText("Sample");
        sampleBtn.addListener(SWT.Selection, e -> loadSample());

        Button reloadBtn = new Button(toolbar, SWT.PUSH);
        reloadBtn.setText("Reload");
        reloadBtn.addListener(SWT.Selection, e -> relayout());

        statusLabel = new Label(toolbar, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Ready");

        // Canvas
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        canvas = new DshtmlCanvas(this, SWT.BORDER, defaultFont);
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        canvas.setBackgroundColor(255, 255, 255);

        // Initialize pipeline components
        parser = new DshtmlParser();
        wrapper = new WordWrapper();
        layout = new LayoutEngine();
        measurer = new TextMeasurer(canvas);
        mdConverter = new MarkdownConverter();

        // Handle resize - only relayout if width changed
        canvas.addListener(SWT.Resize, e -> {
            int newWidth = canvas.getCanvasWidth();
            if (newWidth > 0 && newWidth != lastLayoutWidth) {
                relayout();
            }
        });

        // Load sample on start
        getDisplay().asyncExec(this::loadSample);

        log.info("DshtmlEditorPoc_Frame created");
    }

    private void loadSample() {
        loadHtml(SAMPLE_DSHTML, "sample");
    }

    private void loadHtmlFile() {
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setFilterExtensions(new String[]{"*.html", "*.xhtml", "*.*"});
        dialog.setFilterNames(new String[]{"HTML Files", "XHTML Files", "All Files"});

        String path = dialog.open();
        if (path != null) {
            try {
                String html = Files.readString(Path.of(path), StandardCharsets.UTF_8);
                loadHtml(html, Path.of(path).getFileName().toString());
            } catch (IOException e) {
                log.error("Failed to load HTML file: {}", path, e);
                statusLabel.setText("Error: " + e.getMessage());
            }
        }
    }

    private void loadMarkdownFile() {
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setFilterExtensions(new String[]{"*.md", "*.markdown", "*.*"});
        dialog.setFilterNames(new String[]{"Markdown Files", "Markdown Files", "All Files"});

        String path = dialog.open();
        if (path != null) {
            try {
                String markdown = Files.readString(Path.of(path), StandardCharsets.UTF_8);
                String html = mdConverter.convert(markdown);
                loadHtml(html, Path.of(path).getFileName().toString());
            } catch (IOException e) {
                log.error("Failed to load Markdown file: {}", path, e);
                statusLabel.setText("Error: " + e.getMessage());
            }
        }
    }

    /**
     * Load a file from the given path.
     * Detects file type by extension (.md = markdown, others = HTML).
     * Called from FileBrowser2 context menu.
     */
    public void loadFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        try {
            String content = Files.readString(path, StandardCharsets.UTF_8);
            if (name.endsWith(".md") || name.endsWith(".markdown")) {
                String html = mdConverter.convert(content);
                loadHtml(html, path.getFileName().toString());
            } else {
                loadHtml(content, path.getFileName().toString());
            }
        } catch (IOException e) {
            log.error("Failed to load file: {}", path, e);
            statusLabel.setText("Error: " + e.getMessage());
        }
    }

    private Document currentDocument;
    private String currentSource;

    private void loadHtml(String html, String sourceName) {
        try {
            long start = System.currentTimeMillis();

            // Parse
            currentDocument = parser.parse(html);
            currentSource = sourceName;

            // Layout and render
            relayout();

            long elapsed = System.currentTimeMillis() - start;
            statusLabel.setText(String.format("Loaded %s: %d blocks in %dms",
                    sourceName, currentDocument.blocks.size(), elapsed));

        } catch (Exception e) {
            log.error("Failed to parse HTML", e);
            statusLabel.setText("Parse error: " + e.getMessage());
        }
    }

    private void relayout() {
        if (currentDocument == null) {
            return;
        }

        int viewportWidth = canvas.getCanvasWidth();
        if (viewportWidth <= 0) {
            return;
        }

        try {
            // Pipeline: Document -> Layout -> Lines
            log.debug("Document: {}", currentDocument);
            for (Block b : currentDocument.blocks) {
                log.debug("  {}", b);
            }

            List<Line> lines = layout.layoutDocument(currentDocument, measurer, wrapper, viewportWidth);
            int docHeight = layout.getDocumentHeight(lines);

            log.debug("Layout: {} lines, docHeight={}", lines.size(), docHeight);
            for (Line line : lines) {
                log.debug("  {}", line);
            }

            canvas.setLines(lines, docHeight);
            lastLayoutWidth = viewportWidth;

        } catch (Exception e) {
            log.error("Layout failed", e);
            statusLabel.setText("Layout error: " + e.getMessage());
        }
    }
}
