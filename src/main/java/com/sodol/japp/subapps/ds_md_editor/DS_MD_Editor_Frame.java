package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.dsml.Document;
import com.sodol.japp.dsml.DsmlEditorBaseWithToolbar;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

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
        //toolBar.setLayout(new GridLayout(8, false));
        //toolBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        dsmlEditorBaseWithToolbar = new DsmlEditorBaseWithToolbar(this, SWT.NONE, getApp().getAppFontDataCfg().toFontData());
        dsmlEditorBaseWithToolbar.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Document document = new Document(dsmlEditorBaseWithToolbar.getEditor());

        String testHtml = """
            <p>Paragraphs are separated by a blank line.</p>
            <p>2nd paragraph. <em>Italic</em>, <strong>bold</strong>, and <code>monospace</code>.</p>
            <p>First line.<br/>Second line.<br/>Third with <em>italic</em>.</p>
            """;

        document.parseHtml(testHtml);
        dsmlEditorBaseWithToolbar.setDocument(document);

        log.info("\n" + document.toHtml());

        this.layout(true);

    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

}
