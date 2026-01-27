package com.sodol.japp.subapps.poc.dshtml_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.swt.DS_SashForm;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.BlockParser;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.LayoutContext;
import com.sodol.japp.ui.LogicalFontData;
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
    private DshtmlEditorBaseWithToolbar editorWithToolbar;
    private DshtmlEditorBase canvas;  // Alias for editorWithToolbar.getEditor()
    private CTabFolder tabFolder;

    // Pipeline tabs (may be null if not applicable)
    private CTabItem inputTab;
    private CTabItem htmlTab;      // Only for markdown input
    private CTabItem domTab;
    private CTabItem normalizedTab;
    private CTabItem documentTab;
    private CTabItem linesTab;     // Final rendered lines structure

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
    private DshtmlParser parser;
    private MarkdownConverter mdConverter;

    // Block pipeline (new architecture)
    private BlockParser blockParser;

    // Block border settings (editor owns these, configures DocumentBlock)
    private com.sodol.japp.ui.DS_Canvas.FontRef labelFontRef;
    private int labelFontHeight;

    // UI
    private Label statusLabel;
    private Button showBlocksCheckbox;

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
          <h1><textRun>DSHTML Renderer POC</textRun></h1>
          <p><textRun>This is a proof-of-concept. </textRun><b><textRun>Bold</textRun></b><textRun> and </textRun><i><textRun>italic</textRun></i><textRun> supported.</textRun></p>
          <h2><textRun>Features</textRun></h2>
          <p><textRun>The pipeline transforms DSHTML through several stages.</textRun></p>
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

        // Frame-level toolbar (full width)
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayout(new GridLayout(8, false));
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

        showBlocksCheckbox = new Button(toolbar, SWT.CHECK);
        showBlocksCheckbox.setText("Show Blocks");
        showBlocksCheckbox.addListener(SWT.Selection, e -> refresh());

        Button showCharsCheckbox = new Button(toolbar, SWT.CHECK);
        showCharsCheckbox.setText("Show Chars");
        showCharsCheckbox.addListener(SWT.Selection, e -> {
            canvas.setShowCharBoxes(showCharsCheckbox.getSelection());
        });

        statusLabel = new Label(toolbar, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Ready");

        // Main sash: editor with gutter | pipeline tabs
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left pane: Editor with its own toolbar (empty here) and gutter
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        editorWithToolbar = new DshtmlEditorBaseWithToolbar(mainSash, SWT.NONE, defaultFont);
        canvas = editorWithToolbar.getEditor();

        // Re-layout on canvas resize
        canvas.addListener(SWT.Resize, e -> {
            if (currentResult != null && currentResult.blockRoot != null) {
                refresh();
            }
        });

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
        measurer = new TextMeasurer(canvas);
        mdConverter = new MarkdownConverter();
        blockParser = new BlockParser();

        // Register label font for block borders and calculate height
        labelFontRef = canvas.registerFont(new LogicalFontData("Segoe UI", 10));
        var labelMetrics = canvas.getTextMetrics(labelFontRef);
        labelFontHeight = labelMetrics.ascent() + labelMetrics.descent() + 4;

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

        // Document tab (shows Block tree)
        documentTab = new CTabItem(tabFolder, SWT.NONE);
        documentTab.setText("Blocks");
        Composite documentComp = new Composite(tabFolder, SWT.NONE);
        documentComp.setLayout(new FillLayout());
        documentText = createTextView(documentComp);
        documentTab.setControl(documentComp);

        // Lines tab (shows final rendered line structure)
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

            // Stage 4: Parse to Block tree
            DocumentBlock blockRoot = blockParser.parse(normalizedDom);
            builder.blockRoot(blockRoot);

            // Stage 5: Configure block border settings
            blockRoot.setShowBorders(showBlocksCheckbox.getSelection());
            blockRoot.setBorderIndent(30);
            blockRoot.setLabelFontHeight(labelFontHeight);
            blockRoot.setLabelFont(labelFontRef);

            // Stage 6: Layout
            int viewportWidth = canvas.getCanvasWidth();
            if (viewportWidth > 0) {
                FontProps defaultFont = blockRoot.getStyles().getOrDefault("body",
                        new FontProps("Segoe UI", 14));
                LayoutContext ctx = new LayoutContext(measurer, wrapper, viewportWidth, defaultFont);
                blockRoot.layout(ctx);
            }

            // Stage 7: Collect lines (explicit data structure per pipeline spec)
            builder.lines(blockRoot.getAllLines());

            currentResult = builder.build();

            // Update views
            updateTabs();
            updateCanvas();

            long elapsed = System.currentTimeMillis() - start;
            int blockCount = countBlocks(blockRoot);
            statusLabel.setText(String.format("Loaded %s: %d blocks in %dms",
                    sourceName, blockCount, elapsed));

        } catch (Exception e) {
            log.error("Pipeline failed", e);
            statusLabel.setText("Error: " + e.getMessage());
        }
    }

    private int countBlocks(com.sodol.japp.subapps.poc.dshtml_editor.blocks.Block block) {
        int count = 1;
        if (block instanceof com.sodol.japp.subapps.poc.dshtml_editor.blocks.StructuralBlock sb) {
            for (var child : sb.getChildren()) {
                count += countBlocks(child);
            }
        }
        if (block instanceof com.sodol.japp.subapps.poc.dshtml_editor.blocks.TextBlock tb) {
            for (var child : tb.getChildren()) {
                count += countBlocks(child);
            }
        }
        return count;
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

            // Re-layout block tree
            DocumentBlock blockRoot = currentResult.blockRoot;
            if (blockRoot != null) {
                // Update border settings (may have changed)
                blockRoot.setShowBorders(showBlocksCheckbox.getSelection());

                FontProps defaultFont = blockRoot.getStyles().getOrDefault("body",
                        new FontProps("Segoe UI", 14));
                LayoutContext ctx = new LayoutContext(measurer, wrapper, viewportWidth, defaultFont);
                blockRoot.layout(ctx);
            }

            // Update result (including re-collected lines)
            currentResult = PipelineResult.builder()
                    .inputString(currentResult.inputString)
                    .isMarkdown(currentResult.isMarkdown)
                    .htmlString(currentResult.htmlString)
                    .rawDom(currentResult.rawDom)
                    .normalizedDom(currentResult.normalizedDom)
                    .blockRoot(blockRoot)
                    .lines(blockRoot.getAllLines())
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

        // Show block tree
        if (currentResult.blockRoot != null) {
            documentText.setText(DomFormatter.format(currentResult.blockRoot));
        } else {
            documentText.setText("");
        }

        // Show lines structure
        if (currentResult.lines != null) {
            linesText.setText(DomFormatter.formatLines(currentResult.lines));
        } else {
            linesText.setText("(no lines)");
        }
    }

    private void updateCanvas() {
        if (currentResult == null || currentResult.blockRoot == null) {
            canvas.setDocument(null);
            return;
        }

        // Editor owns the document and draws visible lines
        canvas.setDocument(currentResult.blockRoot);

        // Update gutter width based on line count
        editorWithToolbar.updateGutterWidth();
    }

    @Override
    public void dispose() {
        if (monoFont != null && !monoFont.isDisposed()) {
            monoFont.dispose();
        }
        super.dispose();
    }
}
