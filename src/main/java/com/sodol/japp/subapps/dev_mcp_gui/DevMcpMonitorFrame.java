package com.sodol.japp.subapps.dev_mcp_gui;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows live MCP tool invocations in a DSTable.
 * Updated from the MCP stdio thread via Display.asyncExec().
 */
public class DevMcpMonitorFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private enum Col { TIME, TOOL, DURATION, STATUS }

    private final List<ToolInvocationEntry> entries = new ArrayList<>();
    private DSTable<ToolInvocationEntry> table;

    protected DevMcpMonitorFrame(DevMcpGuiSubapp owner) {
        super(owner);
    }

    @Override
    public String getTitle() {
        return "MCP Monitor";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        setLayout(new FillLayout());

        table = new DSTable<>(this, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);

        table.addColumn(new DSColumn(Col.TIME, "Time", DSColumnType.TEXT, 90, false, null, null));
        table.addColumn(new DSColumn(Col.TOOL, "Tool", DSColumnType.TEXT, 180, false, null, null));
        table.addColumn(new DSColumn(Col.DURATION, "Duration", DSColumnType.TEXT, 70, false, null, null));
        table.addColumn(new DSColumn(Col.STATUS, "Status", DSColumnType.TEXT, 60, false, null, null));

        table.setModel(new DSTableModel<>() {
            @Override
            public List<ToolInvocationEntry> getItems() {
                return entries;
            }

            @Override
            public Object getValue(ToolInvocationEntry item, Enum<?> columnId) {
                return switch ((Col) columnId) {
                    case TIME -> item.getTime();
                    case TOOL -> item.getToolName();
                    case DURATION -> item.getDuration();
                    case STATUS -> item.getStatus();
                };
            }

            @Override
            public void setValue(ToolInvocationEntry item, Enum<?> columnId, Object value) {
                // Read-only table
            }
        });
    }

    /**
     * Add a tool invocation entry. Must be called on the SWT thread.
     */
    public void addEntry(ToolInvocationEntry entry) {
        entries.add(entry);
        if (table != null && !table.isDisposed()) {
            table.refresh();
            // Scroll to bottom
            int itemCount = table.getTable().getItemCount();
            if (itemCount > 0) {
                table.getTable().showItem(table.getTable().getItem(itemCount - 1));
            }
        }
    }
}
