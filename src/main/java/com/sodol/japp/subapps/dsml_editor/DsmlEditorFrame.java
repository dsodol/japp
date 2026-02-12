package com.sodol.japp.subapps.dsml_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.EditableFrame;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.dsml.core.DsmlDocument;
import com.sodol.japp.dsml.core.DsmlEditorBase;
import com.sodol.japp.dsml.core.DsmlEditorBaseWithToolbar;
import com.sodol.japp.dsml.core.EditorFlag;
import com.sodol.japp.dsml.dsml_parser.DSML_Parser;
import com.sodol.japp.dsml.struct.DsmlStructDocument;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.MessageBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

public class DsmlEditorFrame extends ContentFrame implements DS_Cfg, EditableFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static int frameCount = 0;

    protected int frameOrdinal = frameCount++;

    @DS_ORM
    protected boolean showBorders = false;
    @DS_ORM
    protected boolean showTextRuns = false;
    @DS_ORM
    protected boolean showEols = true;
    @DS_ORM
    protected Path filePath;

    protected boolean dirty = false;

    protected DsmlEditorBaseWithToolbar dsmlEditorBaseWithToolbar;

    public DsmlEditorFrame(Subapp owner, Path filePath) {
        super(owner);
        this.filePath = filePath;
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
        toolBar.getSectionRight().addButton("Save As", "Save document to a new file", this::saveAs);

        toolBar.requestLayout();

        FontDataCfg fontCfg = getApp().getAppFontDataCfg();
        FontStyle editorFont = new FontStyle(fontCfg.getName(), fontCfg.getHeight());
        dsmlEditorBaseWithToolbar = new DsmlEditorBaseWithToolbar(this, SWT.NONE, editorFont,
                getApp().getIconCache(), getApp().getDpiScaleX(), getApp().getDpiScaleY());
        dsmlEditorBaseWithToolbar.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        DsmlDocument document = new DsmlDocument(dsmlEditorBaseWithToolbar.getEditor());

        if (filePath != null) {
            try {
                DSML_Parser.parseFile(filePath, document);
            } catch (IOException e) {
                log.error("Failed to load file: {}", filePath, e);
            }
        } else {
            document.initNewEmptyDocument();
        }

        document.clearContentChangedFlag();

        dsmlEditorBaseWithToolbar.getEditor().setOnContentChanged(this::onContentChanged);
        dsmlEditorBaseWithToolbar.getEditor().setOnSelectionChanged(() -> {
            ((DsmlEditorSubapp) getOwnerSubapp()).getPropertiesFrame()
                    .updateFor(dsmlEditorBaseWithToolbar.getEditor().getFocusedSoftPar(), this::onPropertyChanged);
        });
        dsmlEditorBaseWithToolbar.setDocument(document);
        dsmlEditorBaseWithToolbar.getEditor().setBackupNameSupplier(() ->
                filePath != null ? filePath.getFileName().toString() : null);

        this.layout(true);

    }

    @Override
    public String getTitle() {
        String name;
        if (filePath != null) {
            name = filePath.getFileName().toString();
        } else {
            name = "Untitled.dsml";
        }
        return dirty ? "*" + name : name;
    }

    public Path getFilePath() {
        return filePath;
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        log.info("State: {}", t.newState());
        if (t.gainedFocus()) {
            dsmlEditorBaseWithToolbar.getEditor().setFocus();
            if (dirty) {
                getApp().setSaveHandler(this::save);
            }
            getApp().getMenu().setSaveAsHandler(this::saveAs);
        } else if (t.lostFocus()) {
            getApp().setSaveHandler(null);
            getApp().getMenu().setSaveAsHandler(null);
        }
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public ObjectNode getPersistenceSuffix() {
        showBorders = dsmlEditorBaseWithToolbar.getEditor().getFlag(EditorFlag.SHOW_BORDERS);
        showTextRuns = dsmlEditorBaseWithToolbar.getEditor().getFlag(EditorFlag.SHOW_TEXT_RUNS);
        showEols = dsmlEditorBaseWithToolbar.getEditor().getFlag(EditorFlag.SHOW_EOLS);
        return saveToNode();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        dsmlEditorBaseWithToolbar.getEditor().setFlag(EditorFlag.SHOW_BORDERS, showBorders);
        dsmlEditorBaseWithToolbar.getEditor().setFlag(EditorFlag.SHOW_TEXT_RUNS, showTextRuns);
        dsmlEditorBaseWithToolbar.getEditor().setFlag(EditorFlag.SHOW_EOLS, showEols);
    }

    private void checkPerf() {
        DsmlEditorBase editor = dsmlEditorBaseWithToolbar.getEditor();
        if (!editor.hasDocument()) {
            log.warn("No document loaded");
            return;
        }

        int iterations = 100;

        editor.getPerfStats();

        for (int i = 0; i < iterations; i++) {
            editor.calcDimensions();
            editor.redraw();
            editor.update();
        }

        var stats = editor.getPerfStats();

        log.info("Perf ({}x): calcMinWidth avg={}ms, doCalcDimensions avg={}ms, render avg={}ms",
                stats.calcMinWidthCount(),
                String.format("%.3f", stats.calcMinWidthAvgMs()),
                String.format("%.3f", stats.doCalcDimensionsAvgMs()),
                String.format("%.3f", stats.renderAvgMs()));
    }

    private void onContentChanged() {
        if (!dirty) {
            dirty = true;
            updateTabText();
            if (frameState == FrameState.ACTIVE_FOCUS) {
                getApp().setSaveHandler(this::save);
            }
        }
    }

    private void onPropertyChanged() {
        dsmlEditorBaseWithToolbar.getEditor().calcDimensions();
        dsmlEditorBaseWithToolbar.getEditor().redraw();
        onContentChanged();
    }

    private void save() {
        if (filePath == null) {
            saveAs();
            return;
        }
        try {
            dsmlEditorBaseWithToolbar.getEditor().saveToFile(filePath);
            dirty = false;
            updateTabText();
            getApp().setSaveHandler(null);
            log.info("Saved: {}", filePath);
        } catch (IOException e) {
            log.error("Failed to save: {}", filePath, e);
        }
    }

    private void saveAs() {
        FileDialog dialog = new FileDialog(getApp().getShell(), SWT.SAVE);
        dialog.setFilterExtensions(new String[]{"*.dsml", "*.*"});
        dialog.setFilterNames(new String[]{"DSML Files", "All Files"});
        if (filePath != null) {
            dialog.setFilterPath(filePath.getParent().toString());
            dialog.setFileName(filePath.getFileName().toString());
        }
        String result = dialog.open();
        if (result != null) {
            Path newPath = Path.of(result);

            if (Files.exists(newPath)) {
                MessageBox confirm = new MessageBox(getApp().getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
                confirm.setText("Confirm Overwrite");
                confirm.setMessage("File already exists:\n" + newPath.getFileName() + "\n\nOverwrite?");
                if (confirm.open() != SWT.YES) {
                    return;
                }
            }

            Path oldPath = filePath;
            filePath = newPath;
            save();
            ((DsmlEditorSubapp) getOwnerSubapp()).updateFramePath(this, oldPath, filePath);
        }
    }

    @Override
    public boolean isDirty() {
        return dirty;
    }

    @Override
    public void revertToSaved() {
        if (filePath != null) {
            try {
                DsmlDocument newDoc = new DsmlDocument(dsmlEditorBaseWithToolbar.getEditor());
                DSML_Parser.parseFile(filePath, newDoc);
                newDoc.clearContentChangedFlag();
                dsmlEditorBaseWithToolbar.setDocument(newDoc);
            } catch (IOException e) {
                log.error("Failed to reload: {}", filePath, e);
            }
        }
        dirty = false;
        updateTabText();
    }

    @Override
    public void save(Runnable onComplete) {
        save();
        onComplete.run();
    }

    @Override
    public String toString() {
        return "DsmlEditorFrame{" +
                "#" + frameOrdinal +
                ", filePath=" + filePath +
                '}';
    }

    @Override
    public boolean setFocus() {
        return dsmlEditorBaseWithToolbar.getEditor().setFocus();
    }
}
