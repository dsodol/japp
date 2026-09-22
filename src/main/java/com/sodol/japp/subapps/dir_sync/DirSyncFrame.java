package com.sodol.japp.subapps.dir_sync;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Control panel for the sync jobs: pick a source and a destination, add a job, start and stop.
 *
 * <p>The frame owns no sync state. Everything it shows lives on {@link DirSyncSubapp}, so closing
 * this tab leaves the running jobs alone and reopening it shows them still going.
 */
public class DirSyncFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int COL_NAME = 0;
    private static final int COL_FROM = 1;
    private static final int COL_TO = 2;
    private static final int COL_STATE = 3;
    private static final int COL_COPIED = 4;
    private static final int COL_DELETED = 5;
    private static final int COL_ERRORS = 6;
    private static final int COL_STATUS = 7;

    private final DirSyncSubapp subapp;

    private Text fromText;
    private Text toText;
    private Table jobsTable;

    private Button autoStartCheck;
    private Button deleteExtraneousCheck;
    private Text excludesText;
    private Button applyButton;

    private Text logText;
    private Button clearLogButton;
    /** The job whose log is on screen, and how far into it the view has got. */
    private String loggedJobName;
    private long loggedSeq;

    /** Coalesces the bursts of progress callbacks a running scan produces. */
    private volatile boolean refreshScheduled = false;

    public DirSyncFrame(DirSyncSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "DirSync";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        createNewJobGroup();
        createJobsTable();
        createJobButtons();
        createDetailsGroup();
        createLogGroup();

        refreshTable();
    }

    // =========================================================================
    // Layout
    // =========================================================================

    private void createNewJobGroup() {
        Group group = new Group(this, SWT.NONE);
        group.setText("New job");
        group.setLayout(new GridLayout(3, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        new Label(group, SWT.NONE).setText("From:");
        fromText = new Text(group, SWT.SINGLE | SWT.BORDER);
        fromText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button fromBrowse = new Button(group, SWT.PUSH);
        fromBrowse.setText("Browse...");
        fromBrowse.addListener(SWT.Selection, e -> browseInto(fromText, "Directory to watch"));

        new Label(group, SWT.NONE).setText("To:");
        toText = new Text(group, SWT.SINGLE | SWT.BORDER);
        toText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button toBrowse = new Button(group, SWT.PUSH);
        toBrowse.setText("Browse...");
        toBrowse.addListener(SWT.Selection, e -> browseInto(toText, "Directory to sync into"));

        new Label(group, SWT.NONE);
        Button addButton = new Button(group, SWT.PUSH);
        addButton.setText("Add job");
        addButton.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        addButton.addListener(SWT.Selection, e -> addJob());
    }

    private void createJobsTable() {
        jobsTable = new Table(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        jobsTable.setHeaderVisible(true);
        jobsTable.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.heightHint = 200;
        jobsTable.setLayoutData(tableData);

        addColumn("Name", 120);
        addColumn("From", 260);
        addColumn("To", 260);
        addColumn("State", 70);
        addColumn("Copied", 60);
        addColumn("Deleted", 60);
        addColumn("Errors", 55);
        addColumn("Status", 160);

        jobsTable.addListener(SWT.Selection, e -> showDetailsForSelection());
    }

    private void addColumn(String title, int width) {
        TableColumn column = new TableColumn(jobsTable, SWT.NONE);
        column.setText(title);
        column.setWidth(width);
    }

    private void createJobButtons() {
        Composite buttons = new Composite(this, SWT.NONE);
        buttons.setLayout(new GridLayout(5, false));
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        button(buttons, "Start", e -> startSelected());
        button(buttons, "Stop", e -> stopSelected());
        button(buttons, "Start all", e -> { subapp.startAll(); refreshTable(); });
        button(buttons, "Stop all", e -> { subapp.stopAll(); refreshTable(); });
        button(buttons, "Remove", e -> removeSelected());
    }

    private void createDetailsGroup() {
        Group group = new Group(this, SWT.NONE);
        group.setText("Selected job");
        group.setLayout(new GridLayout(3, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        autoStartCheck = new Button(group, SWT.CHECK);
        autoStartCheck.setText("Start on launch");
        autoStartCheck.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        deleteExtraneousCheck = new Button(group, SWT.CHECK);
        deleteExtraneousCheck.setText("Mirror deletions");
        deleteExtraneousCheck.setToolTipText(
                "Delete destination files that no longer exist in the source. Off by default, and "
                        + "never applied during the first scan after a start.");
        GridData deleteData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        deleteData.horizontalSpan = 2;
        deleteExtraneousCheck.setLayoutData(deleteData);

        new Label(group, SWT.NONE).setText("Excludes:");
        excludesText = new Text(group, SWT.SINGLE | SWT.BORDER);
        excludesText.setToolTipText("Semicolon separated globs, matched against each path segment");
        excludesText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        applyButton = new Button(group, SWT.PUSH);
        applyButton.setText("Apply");
        applyButton.addListener(SWT.Selection, e -> applyDetails());

        setDetailsEnabled(false);
    }

    /** The selected job's own log. Read-only; the job is the only writer. */
    private void createLogGroup() {
        Group group = new Group(this, SWT.NONE);
        group.setText("Sync log");
        group.setLayout(new GridLayout(1, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        logText = new Text(group, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        GridData logData = new GridData(SWT.FILL, SWT.FILL, true, true);
        logData.heightHint = 150;
        logText.setLayoutData(logData);

        clearLogButton = new Button(group, SWT.PUSH);
        clearLogButton.setText("Clear");
        clearLogButton.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        clearLogButton.addListener(SWT.Selection, e -> clearLog());
    }

    private Button button(Composite parent, String text, org.eclipse.swt.widgets.Listener listener) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(text);
        button.addListener(SWT.Selection, listener);
        return button;
    }

    // =========================================================================
    // Actions
    // =========================================================================

    private void browseInto(Text target, String message) {
        DirectoryDialog dialog = new DirectoryDialog(getShell());
        dialog.setMessage(message);
        if (!target.getText().isBlank()) {
            dialog.setFilterPath(target.getText());
        }
        String chosen = dialog.open();
        if (chosen != null) {
            target.setText(chosen);
        }
    }

    private void addJob() {
        String from = fromText.getText().trim();
        String to = toText.getText().trim();
        if (from.isEmpty() || to.isEmpty()) {
            warn("Both directories are needed", "Choose a source and a destination first.");
            return;
        }

        DirSyncJobCfg probe = new DirSyncJobCfg("probe", Path.of(from), Path.of(to));
        String problem = DirSyncJob.validate(probe);
        if (problem != null) {
            warn("That pair will not work", problem);
            return;
        }

        DirSyncJob job = subapp.addJob(Path.of(from), Path.of(to));
        if (job == null) {
            warn("Already there", "A job for those two directories exists already.");
            return;
        }

        fromText.setText("");
        toText.setText("");
        refreshTable();
        selectJob(job.getCfg().getName());
    }

    private void startSelected() {
        DirSyncJob job = selectedJob();
        if (job == null) return;
        job.start();
        if (job.getState() == DirSyncJob.State.FAILED) {
            warn("The job did not start", job.getStatus());
        }
        refreshTable();
    }

    private void stopSelected() {
        DirSyncJob job = selectedJob();
        if (job == null) return;
        job.stop();
        refreshTable();
    }

    private void removeSelected() {
        DirSyncJob job = selectedJob();
        if (job == null) return;

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Remove job");
        confirm.setMessage("Remove the job \"" + job.getCfg().getName()
                + "\"? Files already copied are left where they are.");
        if (confirm.open() != SWT.YES) {
            return;
        }

        subapp.removeJob(job.getCfg().getName());
        refreshTable();
        setDetailsEnabled(false);
    }

    /**
     * Write the detail fields back to the selected job. A running job is restarted, because the
     * exclude patterns are compiled and the destination is scanned when the job starts.
     */
    private void applyDetails() {
        DirSyncJob job = selectedJob();
        if (job == null) return;

        DirSyncJobCfg cfg = job.getCfg();
        cfg.setAutoStart(autoStartCheck.getSelection());
        cfg.setDeleteExtraneous(deleteExtraneousCheck.getSelection());
        cfg.setExcludes(excludesText.getText().trim());
        subapp.saveJobs();

        if (job.isRunning()) {
            job.stop();
            job.start();
            log.debug("Restarted job '{}' to apply changed settings", cfg.getName());
        }
        refreshTable();
    }

    // =========================================================================
    // Table
    // =========================================================================

    /**
     * Ask for a redraw from any thread. Jobs report progress per file, so the flag collapses a
     * burst into one pass over the table.
     */
    public void scheduleRefresh() {
        if (refreshScheduled || isDisposed()) {
            return;
        }
        refreshScheduled = true;
        getDisplay().asyncExec(() -> {
            refreshScheduled = false;
            if (!isDisposed()) {
                refreshTable();
            }
        });
    }

    private void refreshTable() {
        if (jobsTable == null || jobsTable.isDisposed()) {
            return;
        }
        String selected = selectedJobName();

        jobsTable.setRedraw(false);
        jobsTable.removeAll();
        for (DirSyncJob job : subapp.getJobs()) {
            DirSyncJobCfg cfg = job.getCfg();
            TableItem item = new TableItem(jobsTable, SWT.NONE);
            item.setText(COL_NAME, cfg.getName());
            item.setText(COL_FROM, String.valueOf(cfg.getFrom()));
            item.setText(COL_TO, String.valueOf(cfg.getTo()));
            item.setText(COL_STATE, job.getState().name().toLowerCase());
            item.setText(COL_COPIED, String.valueOf(job.getCopiedCount()));
            item.setText(COL_DELETED, String.valueOf(job.getDeletedCount()));
            item.setText(COL_ERRORS, String.valueOf(job.getErrorCount()));
            item.setText(COL_STATUS, job.getStatus());
            item.setData(cfg.getName());
        }
        jobsTable.setRedraw(true);

        if (selected != null) {
            selectJob(selected);
        }
        refreshLog();
    }

    /**
     * Bring the log view up to date. Only lines the view has not seen are appended, so a job copying
     * thousands of files does not rewrite the whole widget on every refresh.
     */
    private void refreshLog() {
        if (logText == null || logText.isDisposed()) {
            return;
        }
        DirSyncJob job = selectedJob();
        String name = job == null ? null : job.getCfg().getName();
        if (!Objects.equals(name, loggedJobName)) {
            loggedJobName = name;
            loggedSeq = 0;
            logText.setText("");
        }
        clearLogButton.setEnabled(job != null);
        if (job == null) {
            return;
        }

        DirSyncJob.LogSlice slice = job.logSince(loggedSeq);
        loggedSeq = slice.seq();
        if (slice.reset()) {
            logText.setText("");
        }
        if (slice.lines().isEmpty()) {
            return;
        }
        StringBuilder appended = new StringBuilder();
        for (String line : slice.lines()) {
            appended.append(line).append(System.lineSeparator());
        }
        logText.append(appended.toString());
        logText.setTopIndex(logText.getLineCount() - 1);
    }

    private void clearLog() {
        DirSyncJob job = selectedJob();
        if (job == null) {
            return;
        }
        job.clearLog();
        logText.setText("");
        loggedSeq = 0;
    }

    private void selectJob(String name) {
        for (TableItem item : jobsTable.getItems()) {
            if (name.equals(item.getData())) {
                jobsTable.setSelection(item);
                showDetailsForSelection();
                return;
            }
        }
    }

    private String selectedJobName() {
        TableItem[] selection = jobsTable.getSelection();
        return selection.length == 0 ? null : (String) selection[0].getData();
    }

    private DirSyncJob selectedJob() {
        String name = selectedJobName();
        return name == null ? null : subapp.getJob(name);
    }

    private void showDetailsForSelection() {
        DirSyncJob job = selectedJob();
        if (job == null) {
            setDetailsEnabled(false);
            refreshLog();
            return;
        }
        DirSyncJobCfg cfg = job.getCfg();
        autoStartCheck.setSelection(cfg.isAutoStart());
        deleteExtraneousCheck.setSelection(cfg.isDeleteExtraneous());
        excludesText.setText(cfg.getExcludes());
        setDetailsEnabled(true);
        refreshLog();
    }

    private void setDetailsEnabled(boolean enabled) {
        autoStartCheck.setEnabled(enabled);
        deleteExtraneousCheck.setEnabled(enabled);
        excludesText.setEnabled(enabled);
        applyButton.setEnabled(enabled);
        if (!enabled) {
            autoStartCheck.setSelection(false);
            deleteExtraneousCheck.setSelection(false);
            excludesText.setText("");
        }
    }

    private void warn(String title, String message) {
        MessageBox box = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
        box.setText(title);
        box.setMessage(message);
        box.open();
    }
}
