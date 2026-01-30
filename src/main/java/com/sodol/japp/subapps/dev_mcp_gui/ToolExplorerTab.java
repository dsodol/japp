package com.sodol.japp.subapps.dev_mcp_gui;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tool Explorer tab: lists all registered MCP tools with a root selector and Run button.
 */
public class ToolExplorerTab extends Composite {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private enum Col { NAME, DESCRIPTION }

    private Combo rootCombo;
    private DSTable<ToolSchema> toolTable;
    private Button runButton;
    private final List<ToolSchema> tools = new ArrayList<>();
    private final List<Path> rootPaths = new ArrayList<>();

    private McpContext ctx;
    private SandboxRegistryRealPaths registry;

    public ToolExplorerTab(Composite parent, int style) {
        super(parent, style);
        setLayout(new GridLayout(2, false));

        // Root combo
        Label rootLabel = new Label(this, SWT.NONE);
        rootLabel.setText("Root:");

        rootCombo = new Combo(this, SWT.READ_ONLY | SWT.DROP_DOWN);
        rootCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        rootCombo.addListener(SWT.Selection, this::onRootSelected);

        // Tool table
        toolTable = new DSTable<>(this, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        GridData tableGd = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        toolTable.setLayoutData(tableGd);

        toolTable.addColumn(new DSColumn(Col.NAME, "Tool", DSColumnType.TEXT, 180, false, null, null));
        toolTable.addColumn(new DSColumn(Col.DESCRIPTION, "Description", DSColumnType.TEXT, 400, false, null, null));

        toolTable.setModel(new DSTableModel<>() {
            @Override
            public List<ToolSchema> getItems() {
                return tools;
            }

            @Override
            public Object getValue(ToolSchema item, Enum<?> columnId) {
                return switch ((Col) columnId) {
                    case NAME -> item.name();
                    case DESCRIPTION -> item.description();
                };
            }

            @Override
            public void setValue(ToolSchema item, Enum<?> columnId, Object value) {
                // Read-only
            }
        });

        // Run button
        runButton = new Button(this, SWT.PUSH);
        runButton.setText("Run...");
        runButton.setEnabled(false);
        GridData btnGd = new GridData(SWT.RIGHT, SWT.CENTER, false, false, 2, 1);
        btnGd.widthHint = 100;
        runButton.setLayoutData(btnGd);
        runButton.addListener(SWT.Selection, this::onRunClicked);

        // Enable Run button when a tool is selected
        toolTable.getTable().addListener(SWT.Selection, e -> {
            int idx = toolTable.getTable().getSelectionIndex();
            runButton.setEnabled(idx >= 0 && idx < tools.size());
        });
    }

    /**
     * Initialize with live server data. Called after the MCP server is available.
     */
    public void init(McpContext ctx, SandboxRegistryRealPaths registry) {
        this.ctx = ctx;
        this.registry = registry;

        // Populate roots
        rootPaths.clear();
        rootCombo.removeAll();
        Map<String, Path> roots = registry.getRoots();
        for (Map.Entry<String, Path> entry : roots.entrySet()) {
            rootCombo.add(entry.getValue().toString());
            rootPaths.add(entry.getValue());
        }
        if (rootCombo.getItemCount() > 0) {
            rootCombo.select(0);
        }

        // Populate tools
        tools.clear();
        tools.addAll(ctx.listTools());
        tools.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        toolTable.refresh();

        log.info("Tool Explorer initialized: {} tools, {} roots", tools.size(), rootPaths.size());
    }

    private void onRootSelected(Event e) {
        int idx = rootCombo.getSelectionIndex();
        if (idx >= 0 && idx < rootPaths.size()) {
            Path selectedRoot = rootPaths.get(idx);
            registry.setCurrentDirectory(selectedRoot);
            log.info("Current directory changed to: {}", selectedRoot);
        }
    }

    private void onRunClicked(Event e) {
        int idx = toolTable.getTable().getSelectionIndex();
        if (idx < 0 || idx >= tools.size()) return;

        ToolSchema schema = tools.get(idx);
        ToolRunDialog dialog = new ToolRunDialog(getShell(), schema, ctx);
        dialog.open();
    }
}
