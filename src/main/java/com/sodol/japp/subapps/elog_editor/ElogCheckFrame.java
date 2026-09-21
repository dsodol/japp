package com.sodol.japp.subapps.elog_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.elog.CheckReport;
import com.sodol.japp.elog.Project;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * One project's check: runs the verification over every project file and shows the report in WebView2,
 * whose entries open the offending place in the editor. Multi-instance, one per project id; opened from
 * the project tree and restored by id when pinned. The registration itself is edited in the modal
 * ElogProjectDialog, so this frame holds no form that a concurrent save could contradict.
 */
public final class ElogCheckFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @DS_ORM protected String projectId;
    /** Whether the check also verifies the syslib files, not only the project's own. */
    @DS_ORM protected boolean includeSyslib = true;

    private SectionedBar3 checkBar;
    private ToolbarButton checkButton;
    private Button includeSyslibButton;
    private Label checkStatus;
    private ElogCheckReportView report;
    private boolean checkRunning;

    public ElogCheckFrame(ElogEditorSubapp owner, String projectId) {
        super(owner);
        this.projectId = projectId;
    }

    @Override
    public ElogEditorSubapp getOwnerSubapp() { return (ElogEditorSubapp) super.getOwnerSubapp(); }

    Project project() { return getOwnerSubapp().project(projectId); }

    @Override
    public String getTitle() {
        Project project = project();
        return project == null ? "Elog check" : "Check: " + project.name();
    }

    @Override
    public PanelName getDefaultPanel() { return PanelName.CENTER_LEFT; }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        checkBar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        checkBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        checkButton = checkBar.getSectionLeft().addButton("Check",
                "Verify syntax, keywords and name resolution in every project file", this::runCheck);
        includeSyslibButton = new Button(checkBar.getSectionLeft().getComposite(), SWT.CHECK);
        includeSyslibButton.setText("Include syslib");
        includeSyslibButton.setToolTipText("Also verify the syslib files; the syslib is always used for name resolution");
        includeSyslibButton.setFont(checkBar.getBarFont());
        includeSyslibButton.setSelection(includeSyslib);
        includeSyslibButton.addListener(SWT.Selection, e -> includeSyslib = includeSyslibButton.getSelection());
        checkStatus = checkBar.getSectionRight().addLabel("");
        checkBar.enableWrapping();
        checkBar.requestLayout();

        report = new ElogCheckReportView(this, getApp(), "Press Check to verify the project.", this::openLocation);
        report.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        addListener(SWT.Dispose, e -> {
            checkBar.getBarFont().dispose();
            log.debug("Elog check frame disposed for {}", getTitle());
        });
    }

    @Override
    public void onAppConfigChanged() {
        if (checkBar == null || checkBar.isDisposed()) return;
        checkBar.updateFont(getApp().getAppFontDataCfg().toFontData());
        includeSyslibButton.setFont(checkBar.getBarFont());
        layout(true, true);
    }

    /** The registrations changed: retitle, or close when the project is gone. */
    void projectsChanged() {
        if (isDisposed()) return;
        if (project() == null) {
            close();
            return;
        }
        updateTabText();
    }

    @Override
    public void handleCloseRequest() { close(); }

    // =========================================================================
    // Check
    // =========================================================================

    private void openLocation(Path file, int line, int column) {
        if (file == null) return;
        getOwnerSubapp().openAt(file, line, column, projectId);
    }

    private void runCheck() {
        Project project = project();
        if (project == null || checkRunning) return;
        checkRunning = true;
        checkButton.setEnabled(false);
        checkStatus.setText("Checking " + project.name() + "…");
        checkBar.requestLayout();
        getOwnerSubapp().checkProject(project, includeSyslib, this::showReport, this::showCheckError);
    }

    private void showReport(CheckReport result) {
        if (isDisposed()) return;
        checkRunning = false;
        checkButton.setEnabled(true);
        checkStatus.setText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "  " + result.files()
                + " files, " + result.errors() + " errors, " + result.warnings() + " warnings  (" + result.millis()
                + " ms, " + result.engine() + ")");
        checkBar.requestLayout();
        report.show(result);
    }

    private void showCheckError(String error) {
        if (isDisposed()) return;
        checkRunning = false;
        checkButton.setEnabled(true);
        checkStatus.setText(error);
        checkBar.requestLayout();
        report.showError(error);
    }
}
