package com.sodol.japp.subapps.default_subapp;

import com.sodol.dscw.mcp.tools.env_tools.McpProcessEntry;
import com.sodol.dscw.mcp.tools.env_tools.McpProcessRegistry;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Lists processes launched by MCP tools in this JVM (via {@link McpProcessRegistry}).
 * Completed processes are shown behind a toggle. Kill is a forcible tree kill.
 * The output pane live-tails the selected entry while it runs.
 */
public class McpProcessesFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int REFRESH_MS = 1000;

    private enum Col { STATUS, PID, NAME, STARTED, ENDED }

    private McpProcessesFrameSettings settings;

    private final List<McpProcessEntry> visibleEntries = new ArrayList<>();
    private DSTable<McpProcessEntry> table;
    private Button killButton;
    private Text outputText;

    private McpProcessEntry selectedEntry;
    private McpProcessEntry displayedEntry;
    private int displayedOutputLength = -1;
    private boolean polling;

    public McpProcessesFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "MCP Processes";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        settings = new McpProcessesFrameSettings();
        settings.loadCfg();

        setLayout(new FillLayout());

        SashForm sash = new SashForm(this, SWT.VERTICAL);

        Composite top = new Composite(sash, SWT.NONE);
        top.setLayout(new GridLayout(1, false));

        createControlRow(top);
        createTable(top);

        outputText = new Text(sash, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY | SWT.BORDER);

        sash.setWeights(new int[] { 60, 40 });

        refresh();

        log.debug("McpProcessesFrame created");
    }

    private void createControlRow(Composite parent) {
        Composite controls = new Composite(parent, SWT.NONE);
        controls.setLayout(new GridLayout(3, false));
        controls.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button showCompletedCheck = new Button(controls, SWT.CHECK);
        showCompletedCheck.setText("Show completed");
        showCompletedCheck.setSelection(settings.isShowCompleted());
        showCompletedCheck.addListener(SWT.Selection, e -> {
            settings.setShowCompleted(showCompletedCheck.getSelection());
            settings.saveCfg();
            refresh();
        });

        killButton = new Button(controls, SWT.PUSH);
        killButton.setText("Kill");
        killButton.setEnabled(false);
        killButton.addListener(SWT.Selection, e -> killSelected());

        Button clearButton = new Button(controls, SWT.PUSH);
        clearButton.setText("Clear completed");
        clearButton.addListener(SWT.Selection, e -> {
            McpProcessRegistry.removeCompleted();
            refresh();
        });
    }

    private void createTable(Composite parent) {
        table = new DSTable<>(parent, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        table.addColumn(new DSColumn(Col.STATUS, "Status", DSColumnType.TEXT, 70, false, null, null));
        table.addColumn(new DSColumn(Col.PID, "PID", DSColumnType.TEXT, 60, false, null, null));
        table.addColumn(new DSColumn(Col.NAME, "Name", DSColumnType.TEXT, 180, false, null, null));
        table.addColumn(new DSColumn(Col.STARTED, "Started", DSColumnType.TEXT, 70, false, null, null));
        table.addColumn(new DSColumn(Col.ENDED, "Ended", DSColumnType.TEXT, 70, false, null, null));

        table.setModel(new DSTableModel<>() {
            @Override
            public List<McpProcessEntry> getItems() {
                return visibleEntries;
            }

            @Override
            public Object getValue(McpProcessEntry item, Enum<?> columnId) {
                return switch ((Col) columnId) {
                    case STATUS -> statusText(item);
                    case PID -> String.valueOf(item.getPid());
                    case NAME -> item.getName();
                    case STARTED -> item.getStartTime().format(TIME_FORMAT);
                    case ENDED -> item.getEndTime() != null ? item.getEndTime().format(TIME_FORMAT) : "";
                };
            }

            @Override
            public void setValue(McpProcessEntry item, Enum<?> columnId, Object value) {
                // Read-only table
            }
        });

        table.getTable().addListener(SWT.Selection, e -> onSelectionChanged());
    }

    private String statusText(McpProcessEntry entry) {
        if (entry.isRunning()) {
            return "Running";
        }
        return entry.getExitCode() != null ? "Exit " + entry.getExitCode() : "Exited";
    }

    private void onSelectionChanged() {
        int idx = table.getTable().getSelectionIndex();
        selectedEntry = (idx >= 0 && idx < visibleEntries.size()) ? visibleEntries.get(idx) : null;
        updateOutputPane();
        updateKillButton();
    }

    private void killSelected() {
        if (selectedEntry == null) {
            return;
        }
        selectedEntry.killTree();
        refresh();
    }

    /** Rebuild the visible list from the registry, preserving selection, and refresh dependent controls. */
    private void refresh() {
        if (isDisposed()) {
            return;
        }

        visibleEntries.clear();
        for (McpProcessEntry entry : McpProcessRegistry.list()) {
            if (settings.isShowCompleted() || entry.isRunning()) {
                visibleEntries.add(entry);
            }
        }

        if (selectedEntry != null && !visibleEntries.contains(selectedEntry)) {
            selectedEntry = null;
        }

        table.refresh();

        int idx = selectedEntry != null ? visibleEntries.indexOf(selectedEntry) : -1;
        if (idx >= 0) {
            table.getTable().setSelection(idx);
        }

        updateOutputPane();
        updateKillButton();
    }

    private void updateKillButton() {
        killButton.setEnabled(selectedEntry != null && selectedEntry.isRunning());
    }

    private void updateOutputPane() {
        if (outputText == null || outputText.isDisposed()) {
            return;
        }

        if (selectedEntry != displayedEntry) {
            displayedEntry = selectedEntry;
            displayedOutputLength = -1;
        }

        if (displayedEntry == null) {
            if (displayedOutputLength != 0) {
                outputText.setText("");
                displayedOutputLength = 0;
            }
            return;
        }

        if (displayedEntry.isConsole()) {
            if (displayedOutputLength != 0) {
                outputText.setText("(output in console window)");
                displayedOutputLength = 0;
            }
            return;
        }

        int len = displayedEntry.getOutputLength();
        if (len != displayedOutputLength) {
            displayedOutputLength = len;
            outputText.setText(displayedEntry.getOutputTail());
            outputText.setTopIndex(Math.max(0, outputText.getLineCount() - 1));
        }
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible() && !polling) {
            polling = true;
            refresh();
            scheduleRefresh();
        }
        if (t.becameHidden()) {
            polling = false;
        }
    }

    private void scheduleRefresh() {
        getDisplay().timerExec(REFRESH_MS, () -> {
            if (isDisposed() || !polling) {
                return;
            }
            refresh();
            scheduleRefresh();
        });
    }
}
