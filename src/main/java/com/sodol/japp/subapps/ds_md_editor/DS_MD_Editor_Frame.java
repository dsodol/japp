package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.dsml.*;
import com.sodol.japp.ui.DS_Canvas;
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

        Button useD2DCheck = new Button(toolBar.getSectionLeft().getComposite(), SWT.CHECK);
        useD2DCheck.setText("Use D2D");
        useD2DCheck.setToolTipText("Toggle Direct2D hardware acceleration");
        useD2DCheck.setSelection(true);
        useD2DCheck.addListener(SWT.Selection, e -> {
            DsmlEditorBase editor = dsmlEditorBaseWithToolbar.getEditor();
            editor.setBackend(useD2DCheck.getSelection()
                ? DS_Canvas.Backend.D2D
                : DS_Canvas.Backend.GDI);
        });

        toolBar.requestLayout();

        dsmlEditorBaseWithToolbar = new DsmlEditorBaseWithToolbar(this, SWT.NONE, getApp().getAppFontDataCfg().toFontData());
        dsmlEditorBaseWithToolbar.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Document document = new Document(dsmlEditorBaseWithToolbar.getEditor(), dsmlEditorBaseWithToolbar.getEditor());

        document.setWordWrapEnabled(true);

        Path sampleFile = getApp().getWorkingDirectory().resolve("docs/md_doc_sample.html");
        try {
            document.loadFromFile(sampleFile);
        } catch (IOException e) {
            log.error("Failed to load sample file: {}", sampleFile, e);
        }


/*
        TextRun textRun = new TextRun(new SoftPar(new HardPar(document)));
        textRun.append("haha");
*/

        dsmlEditorBaseWithToolbar.setDocument(document);

        log.info("\n" + document.toHtml());

        this.layout(true);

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

}
