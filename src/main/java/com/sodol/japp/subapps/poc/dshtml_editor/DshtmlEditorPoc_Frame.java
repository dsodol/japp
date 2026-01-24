package com.sodol.japp.subapps.poc.dshtml_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.swt.DS_SashForm;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.FillLayout;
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
 * Split view: left = renderer canvas, right = tabbed pipeline stages.
 */
public class DshtmlEditorPoc_Frame extends SingletonFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Persistence - sash weights
    @DS_ORM protected int canvasWeight = 60;
    @DS_ORM protected int pipelineWeight = 40;

    // UI components
    private DS_SashForm mainSash;
    private DshtmlCanvas canvas;
    private CTabFolder tabFolder;

    // Pipeline tabs (may be null if not applicable)
    private CTabItem inputTab;
    private CTabItem htmlTab;      // Only for markdown input
    private CTabItem domTab;
    private CTabItem normalizedTab;
    private CTabItem documentTab;
    private CTabItem linesTab;

    // Tab content widgets
    private StyledText inputText;
    private StyledText htmlText;
    private StyledText domText;
    private StyledText normalizedText;
    private StyledText documentText;
    private StyledText linesText;

    // Monospace font for text views
    private Font monoFont;

    // Pipeline components
    private TextMeasurer measurer;
    private WordWrapper wrapper;
    private LayoutEngine layout;
    private DshtmlParser parser;
    private MarkdownConverter mdConverter;

    private Label statusLabel;

    // Current pipeline result
    private PipelineResult currentResult;

    // Sample DSHTML for testing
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

    // === Persistence ===

    @Override
    public ObjectNode getPersistenceSuffix() {
        // Capture sash weights before saving
        if (mainSash != null && !mainSash.isDisposed()) {
            int[] w = mainSash.getWeights();
            canvasWeight = w[0];
            pipelineWeight = w[1];
        }
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        // Apply weights if sash exists
        if (mainSash != null && !mainSash.isDisposed()) {
            mainSash.setWeights(new int[]{canvasWeight, pipelineWeight});
            mainSash.layout(true);
        }
    }

    @Override
    public void createContent() {
        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        // Create monospace font
        monoFont = new Font(getDisplay(), new FontData("Consolas", 10, SWT.NORMAL));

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
        reloadBtn.setText("Refresh");
        reloadBtn.addListener(SWT.Selection, e -> refresh());

        statusLabel = new Label(toolbar, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Ready");

        // Main sash: canvas | pipeline tabs
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left pane: Canvas
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        canvas = new DshtmlCanvas(mainSash, SWT.BORDER, defaultFont);
        canvas.setBackgroundColor(255, 255, 255);

        // Right pane: Tab folder
        tabFolder = new CTabFolder(mainSash, SWT.BORDER | SWT.BOTTOM);
        tabFolder.setSimple(false);

        // Create all tabs (some may be hidden based on input type)
        createTabs();

        // Apply sash weights
        mainSash.setWeights(new int[]{canvasWeight, pipelineWeight});

        // Initialize pipeline components
        parser = new DshtmlParser();
        wrapper = new WordWrapper();
        layout = new LayoutEngine();
        measurer = new TextMeasurer(canvas);
        mdConverter = new MarkdownConverter();

        // Load sample on start
        getDisplay().asyncExec(this::loadSample);

        log.info("DshtmlEditorPoc_Frame created");
    }

    private void createTabs() {
        // Input tab - always present
        inputTab = new CTabItem(tabFolder, SWT.NONE);
        inputTab.setText("Input");
        Composite inputComp = new Composite(tabFolder, SWT.NONE);
        inputComp.setLayout(new FillLayout());
        inputText = createTextView(inputComp);
        inputTab.setControl(inputComp);

        // HTML tab - only for markdown input (created but may be hidden)
        htmlTab = new CTabItem(tabFolder, SWT.NONE);
        htmlTab.setText("HTML");
        Composite htmlComp = new Composite(tabFolder, SWT.NONE);
        htmlComp.setLayout(new FillLayout());
        htmlText = createTextView(htmlComp);
        htmlTab.setControl(htmlComp);

        // DOM tab
        domTab = new CTabItem(tabFolder, SWT.NONE);
        domTab.setText("DOM");
        Composite domComp = new Composite(tabFolder, SWT.NONE);
        domComp.setLayout(new FillLayout());
        domText = createTextView(domComp);
        domTab.setControl(domComp);

        // Normalized tab
        normalizedTab = new CTabItem(tabFolder, SWT.NONE);
        normalizedTab.setText("Normalized");
        Composite normalizedComp = new Composite(tabFolder, SWT.NONE);
        normalizedComp.setLayout(new FillLayout());
        normalizedText = createTextView(normalizedComp);
        normalizedTab.setControl(normalizedComp);

        // Document tab
        documentTab = new CTabItem(tabFolder, SWT.NONE);
        documentTab.setText("Document");
        Composite documentComp = new Composite(tabFolder, SWT.NONE);
        documentComp.setLayout(new FillLayout());
        documentText = createTextView(documentComp);
        documentTab.setControl(documentComp);

        // Lines tab
        linesTab = new CTabItem(tabFolder, SWT.NONE);
        linesTab.setText("Lines");
        Composite linesComp = new Composite(tabFolder, SWT.NONE);
        linesComp.setLayout(new FillLayout());
        linesText = createTextView(linesComp);
        linesTab.setControl(linesComp);

        // Select first tab
        tabFolder.setSelection(0);
    }

    private StyledText createTextView(Composite parent) {
        StyledText text = new StyledText(parent, SWT.MULTI | SWT.H_SCROLL | SWT.V_SCROLL | SWT.READ_ONLY);
        text.setFont(monoFont);
        text.setBackground(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        return text;
    }

    private void loadSample() {
        processPipeline(SAMPLE_DSHTML, false, "sample");
    }

    private void loadHtmlFile() {
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setFilterExtensions(new String[]{"*.html", "*.xhtml", "*.*"});
        dialog.setFilterNames(new String[]{"HTML Files", "XHTML Files", "All Files"});

        String path = dialog.open();
        if (path != null) {
            try {
                String html = Files.readString(Path.of(path), StandardCharsets.UTF_8);
                processPipeline(html, false, Path.of(path).getFileName().toString());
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
                processPipeline(markdown, true, Path.of(path).getFileName().toString());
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
            boolean isMarkdown = name.endsWith(".md") || name.endsWith(".markdown");
            processPipeline(content, isMarkdown, path.getFileName().toString());
        } catch (IOException e) {
            log.error("Failed to load file: {}", path, e);
            statusLabel.setText("Error: " + e.getMessage());
        }
    }

    /**
     * Process the full pipeline and update all views.
     */
    private void processPipeline(String input, boolean isMarkdown, String sourceName) {
        try {
            long start = System.currentTimeMillis();

            PipelineResult.Builder builder = PipelineResult.builder()
                    .inputString(input)
                    .isMarkdown(isMarkdown)
                    .sourceName(sourceName);

            // Stage 1: Markdown conversion (if needed)
            String html;
            if (isMarkdown) {
                html = mdConverter.convert(input);
                builder.htmlString(html);
            } else {
                html = input;
            }

            // Stage 2: Parse to raw DOM
            org.jsoup.nodes.Document rawDom = parser.parseToRawDom(html);
            builder.rawDom(rawDom);

            // Stage 3: Normalize
            org.jsoup.nodes.Document normalizedDom = parser.normalize(rawDom);
            builder.normalizedDom(normalizedDom);

            // Stage 4: Extract Document
            Document document = parser.extractDocument(normalizedDom);
            builder.document(document);

            // Stage 5: Layout
            int viewportWidth = canvas.getCanvasWidth();
            List<Line> lines;
            if (viewportWidth > 0) {
                lines = layout.layoutDocument(document, measurer, wrapper, viewportWidth);
            } else {
                lines = List.of();
            }
            builder.lines(lines);

            currentResult = builder.build();

            // Update views
            updateTabs();
            updateCanvas();

            long elapsed = System.currentTimeMillis() - start;
            statusLabel.setText(String.format("Loaded %s: %d blocks in %dms",
                    sourceName, document.blocks.size(), elapsed));

        } catch (Exception e) {
            log.error("Pipeline failed", e);
            statusLabel.setText("Error: " + e.getMessage());
        }
    }

    /**
     * Refresh: re-run layout with current viewport width and update views.
     */
    private void refresh() {
        if (currentResult == null) {
            return;
        }

        try {
            int viewportWidth = canvas.getCanvasWidth();
            if (viewportWidth <= 0) {
                return;
            }

            // Re-layout
            List<Line> lines = layout.layoutDocument(currentResult.document, measurer, wrapper, viewportWidth);

            // Update result with new lines
            currentResult = PipelineResult.builder()
                    .inputString(currentResult.inputString)
                    .isMarkdown(currentResult.isMarkdown)
                    .htmlString(currentResult.htmlString)
                    .rawDom(currentResult.rawDom)
                    .normalizedDom(currentResult.normalizedDom)
                    .document(currentResult.document)
                    .lines(lines)
                    .sourceName(currentResult.sourceName)
                    .build();

            // Update views
            updateTabs();
            updateCanvas();

        } catch (Exception e) {
            log.error("Refresh failed", e);
            statusLabel.setText("Refresh error: " + e.getMessage());
        }
    }

    private void updateTabs() {
        if (currentResult == null) {
            return;
        }

        // Show/hide HTML tab based on input type
        if (currentResult.isMarkdown) {
            htmlTab.getControl().setVisible(true);
        } else {
            htmlTab.getControl().setVisible(false);
        }

        // Update tab contents
        inputText.setText(currentResult.inputString != null ? currentResult.inputString : "");

        if (currentResult.isMarkdown && currentResult.htmlString != null) {
            htmlText.setText(currentResult.htmlString);
        } else {
            htmlText.setText("(Not applicable - input was HTML)");
        }

        if (currentResult.rawDom != null) {
            domText.setText(DomFormatter.format(currentResult.rawDom));
        } else {
            domText.setText("");
        }

        if (currentResult.normalizedDom != null) {
            normalizedText.setText(DomFormatter.format(currentResult.normalizedDom));
        } else {
            normalizedText.setText("");
        }

        if (currentResult.document != null) {
            documentText.setText(DomFormatter.format(currentResult.document));
        } else {
            documentText.setText("");
        }

        if (currentResult.lines != null) {
            linesText.setText(DomFormatter.format(currentResult.lines));
        } else {
            linesText.setText("");
        }
    }

    private void updateCanvas() {
        if (currentResult == null || currentResult.lines == null) {
            return;
        }

        int docHeight = layout.getDocumentHeight(currentResult.lines);
        canvas.setLines(currentResult.lines, docHeight);
    }

    @Override
    public void dispose() {
        if (monoFont != null && !monoFont.isDisposed()) {
            monoFont.dispose();
        }
        super.dispose();
    }
}
