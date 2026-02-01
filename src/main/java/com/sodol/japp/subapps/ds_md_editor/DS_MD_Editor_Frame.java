package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.dsml.*;
import com.sodol.japp.dsml.md_parser.MD_Parser;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

public class DS_MD_Editor_Frame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected DsmlEditorBaseWithToolbar dsmlEditorBaseWithToolbar;

    public DS_MD_Editor_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public void createContent() {

        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        SectionedBar3 toolBar = new SectionedBar3(this, this.getApp().getAppFontDataCfg().toFontData());
        toolBar.getSectionLeft().addButton("Check Perf", "Measure calcDimensions and render time", this::checkPerf);
        toolBar.getSectionLeft().addButton("Test GCP", "Test GetCharacterPlacementW performance", this::testGetCharacterPositions);

        Button wordWrapCheck = new Button(toolBar.getSectionLeft().getComposite(), SWT.CHECK);
        wordWrapCheck.setText("Word Wrap");
        wordWrapCheck.setToolTipText("Toggle word wrapping");
        wordWrapCheck.setSelection(true);
        wordWrapCheck.addListener(SWT.Selection, e -> {
            Document doc = dsmlEditorBaseWithToolbar.getEditor().getDocument();
            if (doc != null) {
                doc.setWordWrapEnabled(wordWrapCheck.getSelection());
                doc.calcDimensions();
                dsmlEditorBaseWithToolbar.getEditor().redraw();
            }
        });

        toolBar.requestLayout();

        FontDataCfg fontCfg = getApp().getAppFontDataCfg();
        FontStyle editorFont = new FontStyle(fontCfg.getName(), fontCfg.getHeight());
        dsmlEditorBaseWithToolbar = new DsmlEditorBaseWithToolbar(this, SWT.NONE, editorFont,
                getApp().getDpiScaleX(), getApp().getDpiScaleY());
        dsmlEditorBaseWithToolbar.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Document document = new Document(dsmlEditorBaseWithToolbar.getEditor());

        document.setWordWrapEnabled(wordWrapCheck.getSelection());


        //Path sampleFile = getApp().getWorkingDirectory().resolve("docs/md_doc_sample.html");
        //try {
        //    document.loadFromFile(sampleFile);
        //} catch (IOException e) {
        //    log.error("Failed to load sample file: {}", sampleFile, e);
        //}

        Path sampleFile = getApp().getWorkingDirectory().resolve("docs/md_doc_ref.md");

        //Path sampleFile = getApp().getWorkingDirectory().resolve("docs/md_doc_sample_01.md");

        //Path sampleFile = getApp().getWorkingDirectory().resolve("data_runtime\\md_examples\\Orion_Book_md_example.md");

/*
        try {
            document.loadFromMarkdownFile(sampleFile);
        } catch (IOException e) {
            log.error("Failed to load sample file: {}", sampleFile, e);
        }
*/

        try {
            MD_Parser.parseFile(sampleFile, document);
        } catch (IOException e) {
            log.error("Failed to load sample file: {}", sampleFile, e);
        }

/*
        TextRun textRun = new TextRun(new SoftPar(new HardPar(document)));
        textRun.append("Haha");
*/
        document.setShowBordersRecursive(false);

        dsmlEditorBaseWithToolbar.setDocument(document);

        //log.info("\n" + document.toHtml());

        this.layout(true);

    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ACTIVE_FOCUS) {
            dsmlEditorBaseWithToolbar.getEditor().setFocus();
        }
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    private void checkPerf() {
        Document doc = dsmlEditorBaseWithToolbar.getEditor().getDocument();
        if (doc == null) {
            log.warn("No document loaded");
            return;
        }

        int iterations = 100;

        // Clear any existing stats
        doc.getPerfStats();

        // Run iterations
        DsmlEditorBase editor = dsmlEditorBaseWithToolbar.getEditor();
        for (int i = 0; i < iterations; i++) {
            doc.calcDimensions();
            editor.redraw();
            editor.update();
        }

        // Get accumulated stats (resets counters)
        var stats = doc.getPerfStats();

        log.info("Perf ({}x): calcMinWidth avg={}ms, doCalcDimensions avg={}ms, render avg={}ms",
                stats.calcMinWidthCount(),
                String.format("%.3f", stats.calcMinWidthAvgMs()),
                String.format("%.3f", stats.doCalcDimensionsAvgMs()),
                String.format("%.3f", stats.renderAvgMs()));
    }

    private void testGetCharacterPositions() {
/*
        DsmlEditorBase editor = dsmlEditorBaseWithToolbar.getEditor();
        IFontRef fontRef = editor.getDefaultFont();

        // 1,000 iterations (warmup + measurement)
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            fontRef.getCharPairWidth('a', 'b');
        }
        long t1000 = System.nanoTime() - start;

        // 100,000 iterations
        start = System.nanoTime();
        for (int i = 0; i < 100_000; i++) {
            fontRef.getCharPairWidth('a', 'b');
        }
        long t100k = System.nanoTime() - start;

        // Single execution (after warmup)
        start = System.nanoTime();
        fontRef.getCharPairWidth('a', 'b');
        long single = System.nanoTime() - start;

        log.info("getCharPairWidth perf: single avg={}ms, 1000x total={}ms, 100000x total={}ms",
                String.format("%.3f", single / 1_000_000.0),
                String.format("%.1f", t1000 / 1_000_000.0),
                String.format("%.1f", t100k / 1_000_000.0));
*/
    }

}
