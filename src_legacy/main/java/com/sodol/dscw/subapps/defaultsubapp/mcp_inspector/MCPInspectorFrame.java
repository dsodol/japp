package com.sodol.dscw.subapps.defaultsubapp.mcp_inspector;

import com.sodol.dscw.DSThread;
import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.defaultsubapp.McpServerEntry;
import com.sodol.dscw.mcp.generic.MCP_Inspector_CLI;
import com.sodol.dscw.ui.HttpExchange;
import com.sodol.dscw.ui.HttpLogPanel;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.*;

/**
 * MCP Inspector frame for testing MCP servers.
 *
 * Features:
 * - Save/manage known servers
 * - OAuth 2.1 with PKCE authentication
 * - HTML-based chat-style view of HTTP request/response flow
 * - Configurable detail level (compact/medium/full)
 * - JSON syntax highlighting
 */
public class MCPInspectorFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    // UI controls
    private Combo serverCombo;
    private Text urlText;
    private Button connectButton;
    private HttpLogPanel logPanel;

    // State
    private java.util.List<McpServerEntry> servers = new ArrayList<>();
    private MCPInspectorFrameSettings settings;

    public MCPInspectorFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, MCPInspectorFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "MCP Inspector";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void saveInnerUISettings() {
        // Copy current state to settings
        settings.setSelectedServerIndex(serverCombo.getSelectionIndex());
        settings.setLastManualUrl(urlText.getText());
        settings.setDetailLevel(logPanel.getDetailLevel().name());
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new MCPInspectorFrameSettings());

        setLayout(new GridLayout(1, false));

        // Row 1: Server selection, URL, Connect (wraps to multiple rows if narrow)
        Composite row1 = new Composite(this, SWT.NONE);
        row1.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.wrap = true;
        rowLayout.spacing = 5;
        rowLayout.marginHeight = 2;
        rowLayout.marginWidth = 0;
        row1.setLayout(rowLayout);

        Label serverLabel = new Label(row1, SWT.NONE);
        serverLabel.setText("Server:");

        serverCombo = new Combo(row1, SWT.DROP_DOWN | SWT.READ_ONLY);
        serverCombo.setLayoutData(new RowData(120, SWT.DEFAULT));
        serverCombo.addListener(SWT.Selection, e -> onServerSelected());

        Button addButton = new Button(row1, SWT.PUSH);
        addButton.setText("+");
        addButton.addListener(SWT.Selection, e -> addServer());

        Button removeButton = new Button(row1, SWT.PUSH);
        removeButton.setText("-");
        removeButton.addListener(SWT.Selection, e -> removeServer());

        urlText = new Text(row1, SWT.BORDER);
        urlText.setLayoutData(new RowData(250, SWT.DEFAULT));
        // Restore last manual URL or use default
        String savedUrl = settings.getLastManualUrl();
        urlText.setText(savedUrl != null && !savedUrl.isEmpty() ? savedUrl : "http://localhost:43875/mcp");

        connectButton = new Button(row1, SWT.PUSH);
        connectButton.setText("Connect");
        connectButton.addListener(SWT.Selection, e -> doConnect());

        // Separator
        Label sep = new Label(this, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // HTTP log panel (includes detail level combo and browser)
        logPanel = new HttpLogPanel(this, SWT.NONE);
        logPanel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Save detail level when changed
        logPanel.setOnDetailLevelChanged(this::saveDetailLevel);

        loadServers();
        loadDetailLevel();
    }

    // ======================== Detail Level ========================

    protected void loadDetailLevel() {
        try {
            HttpLogPanel.DetailLevel level = HttpLogPanel.DetailLevel.valueOf(settings.getDetailLevel());
            logPanel.setDetailLevel(level);
        } catch (IllegalArgumentException e) {
            logPanel.setDetailLevel(HttpLogPanel.DetailLevel.MEDIUM);
        }
    }

    protected void saveDetailLevel() {
        settings.setDetailLevel(logPanel.getDetailLevel().name());
    }

    // ======================== Server Management ========================

    protected void loadServers() {
        servers = new ArrayList<>();
        // Persistence removed - always create default server
        servers.add(new McpServerEntry("Local DS", "http://localhost:43875/mcp", "ds", "sdfhgdgfhdf"));
        refreshServerCombo();
    }

    protected void saveServers() {
        // Persistence removed - no-op
    }

    protected void refreshServerCombo() {
        serverCombo.removeAll();
        for (McpServerEntry server : servers) {
            serverCombo.add(server.getName());
        }
        if (!servers.isEmpty()) {
            // Select saved server index
            int idx = settings.getSelectedServerIndex();
            if (idx >= 0 && idx < servers.size()) {
                serverCombo.select(idx);
            } else {
                serverCombo.select(0);
            }
            onServerSelected(false);  // Don't save during restore
        }
    }

    protected void onServerSelected() {
        onServerSelected(true);
    }

    protected void onServerSelected(boolean persist) {
        int idx = serverCombo.getSelectionIndex();
        if (idx >= 0 && idx < servers.size()) {
            McpServerEntry server = servers.get(idx);
            urlText.setText(server.getUrl());
            if (persist) {
                settings.setSelectedServerIndex(idx);
            }
        }
    }

    protected void addServer() {
        AddServerDialog dialog = new AddServerDialog(getShell());
        McpServerEntry entry = dialog.open();
        if (entry != null) {
            servers.add(entry);
            saveServers();
            refreshServerCombo();
            serverCombo.select(servers.size() - 1);
            onServerSelected();
            addInfoExchange("Added server: " + entry.getName());
        }
    }

    protected void removeServer() {
        int idx = serverCombo.getSelectionIndex();
        if (idx >= 0 && idx < servers.size()) {
            McpServerEntry removed = servers.remove(idx);
            saveServers();
            refreshServerCombo();
            addInfoExchange("Removed server: " + removed.getName());
        }
    }

    // ======================== Connect Flow ========================

    protected void doConnect() {
        int idx = serverCombo.getSelectionIndex();
        if (idx < 0 || idx >= servers.size()) {
            addErrorExchange("Select a server first");
            return;
        }

        McpServerEntry server = servers.get(idx);
        connectButton.setEnabled(false);
        logPanel.setExchanges(new ArrayList<>());  // Clear previous

        new DSThread(this, () -> {
            try {
                // Get base URL (strip /mcp suffix if present)
                String baseUrl = server.getBaseUrl();

                MCP_Inspector_CLI inspector = new MCP_Inspector_CLI(
                    baseUrl,
                    server.getClientId(),
                    server.getClientSecret()
                );

                inspector.setFlowListener(new InspectorAdapter());
                inspector.inspectServer();

            } catch (Exception e) {
                addErrorExchangeAsync("Inspection failed: " + e.getMessage());
                log.error("Inspection failed", e);
            } finally {
                Display.getDefault().asyncExec(() -> connectButton.setEnabled(true));
            }
        }, "Inspect").start();
    }

    // ======================== Exchange Management ========================

    protected void addExchange(HttpExchange exchange) {
        logPanel.addExchange(exchange);
    }

    protected void addExchangeAsync(HttpExchange exchange) {
        logPanel.addExchange(exchange);  // HttpLogPanel is thread-safe
    }

    protected void addInfoExchange(String message) {
        logPanel.addInfoMessage(message);
    }

    protected void addInfoExchangeAsync(String message) {
        logPanel.addInfoMessage(message);  // HttpLogPanel is thread-safe
    }

    protected void addErrorExchange(String message) {
        logPanel.addErrorMessage(message);
    }

    protected void addErrorExchangeAsync(String message) {
        logPanel.addErrorMessage(message);  // HttpLogPanel is thread-safe
    }

    // ======================== Inspector Flow Adapter ========================

    /**
     * Bridges MCP_Inspector_CLI events to HttpLogPanel.
     * Pairs request/response callbacks to create HttpExchange objects.
     */
    private class InspectorAdapter implements MCP_Inspector_CLI.InspectorFlowListener {
        private String pendingMethod;
        private String pendingUrl;
        private Map<String, String> pendingHeaders;
        private String pendingBody;
        private long pendingStartTime;

        @Override
        public void onInspectionStarted(String baseUrl) {
            addInfoExchangeAsync("Starting inspection of " + baseUrl);
        }

        @Override
        public void onInspectionCompleted(boolean success) {
            addInfoExchangeAsync(success ? "Inspection completed successfully" : "Inspection failed");
        }

        @Override
        public void onInspectionFailed(String phase, Exception error) {
            addErrorExchangeAsync("Inspection failed in phase '" + phase + "': " + error.getMessage());
        }

        @Override
        public void onPhaseStarted(int phaseNumber, String phaseName) {
            addInfoExchangeAsync("Phase " + phaseNumber + ": " + phaseName);
        }

        @Override
        public void onPhaseCompleted(int phaseNumber, String phaseName) {
            // Silent - phase start is enough
        }

        @Override
        public void onHttpRequest(String method, String url, Map<String, String> headers, String body) {
            pendingMethod = method;
            pendingUrl = url;
            pendingHeaders = new LinkedHashMap<>(headers);
            pendingBody = body;
            pendingStartTime = System.currentTimeMillis();
        }

        @Override
        public void onHttpResponse(int statusCode, Map<String, java.util.List<String>> headers, String body) {
            long duration = System.currentTimeMillis() - pendingStartTime;

            // Convert Map<String, List<String>> to Map<String, String>
            Map<String, String> respHeaders = new LinkedHashMap<>();
            headers.forEach((k, v) -> respHeaders.put(k, String.join(", ", v)));

            HttpExchange exchange = new HttpExchange(
                System.currentTimeMillis(),
                pendingMethod,
                pendingUrl,
                pendingHeaders,
                pendingBody,
                statusCode,
                null,  // statusMessage not provided by CLI
                respHeaders,
                body,
                duration
            );

            addExchangeAsync(exchange);
        }

        @Override
        public void onUnauthorizedAttempt(String endpoint, int expectedStatus, int actualStatus) {
            // Already shown via HTTP exchange
        }

        @Override
        public void onOAuthMetadataDiscovered(String endpoint, com.fasterxml.jackson.databind.JsonNode metadata) {
            // Already shown via HTTP exchange
        }

        @Override
        public void onPkceGenerated(String verifier, String challenge) {
            addInfoExchangeAsync("PKCE: verifier=" + verifier.substring(0, 8) + "..., challenge=" + challenge.substring(0, 8) + "...");
        }

        @Override
        public void onAuthorizationCodeReceived(String code) {
            addInfoExchangeAsync("Authorization code received");
        }

        @Override
        public void onTokensReceived(String accessToken, String refreshToken) {
            addInfoExchangeAsync("Access token received" + (refreshToken != null ? " (with refresh token)" : ""));
        }

        @Override
        public void onSessionEstablished(String sessionId, String protocolVersion) {
            addInfoExchangeAsync("Session established: " + sessionId + " (protocol " + protocolVersion + ")");
        }

        @Override
        public void onToolsDiscovered(java.util.List<String> toolNames) {
            addInfoExchangeAsync("Tools discovered: " + String.join(", ", toolNames));
        }

        @Override
        public void onToolCalled(String toolName, com.fasterxml.jackson.databind.JsonNode arguments, com.fasterxml.jackson.databind.JsonNode result) {
            addInfoExchangeAsync("Tool '" + toolName + "' called successfully");
        }

        @Override
        public void onSseStreamOpened() {
            addInfoExchangeAsync("SSE stream opened");
        }

        @Override
        public void onSseEvent(String eventType, String data) {
            addInfoExchangeAsync("SSE event: " + eventType);
        }

        @Override
        public void onWarning(String message) {
            addInfoExchangeAsync("Warning: " + message);
        }

        @Override
        public void onError(String message, Exception error) {
            addErrorExchangeAsync("Error: " + message);
        }
    }

    // ======================== Add Server Dialog ========================

    protected class AddServerDialog extends Dialog {
        private McpServerEntry result;

        public AddServerDialog(Shell parent) {
            super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        }

        public McpServerEntry open() {
            Shell parent = getParent();
            Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            shell.setText("Add MCP Server");
            shell.setLayout(new GridLayout(2, false));

            new Label(shell, SWT.NONE).setText("Name:");
            Text nameText = new Text(shell, SWT.BORDER);
            nameText.setLayoutData(new GridData(200, SWT.DEFAULT));

            new Label(shell, SWT.NONE).setText("URL:");
            Text urlText = new Text(shell, SWT.BORDER);
            urlText.setLayoutData(new GridData(200, SWT.DEFAULT));
            urlText.setText("http://localhost:43875/mcp");

            new Label(shell, SWT.NONE).setText("Client ID:");
            Text clientIdText = new Text(shell, SWT.BORDER);
            clientIdText.setLayoutData(new GridData(200, SWT.DEFAULT));
            clientIdText.setText("ds");

            new Label(shell, SWT.NONE).setText("Client Secret:");
            Text clientSecretText = new Text(shell, SWT.BORDER);
            clientSecretText.setLayoutData(new GridData(200, SWT.DEFAULT));
            clientSecretText.setText("sdfhgdgfhdf");

            Composite buttons = new Composite(shell, SWT.NONE);
            GridData buttonsData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
            buttonsData.horizontalSpan = 2;
            buttons.setLayoutData(buttonsData);
            buttons.setLayout(new GridLayout(2, true));

            Button okButton = new Button(buttons, SWT.PUSH);
            okButton.setText("OK");
            okButton.setLayoutData(new GridData(80, SWT.DEFAULT));
            okButton.addListener(SWT.Selection, e -> {
                result = new McpServerEntry(
                    nameText.getText().trim(),
                    urlText.getText().trim(),
                    clientIdText.getText().trim(),
                    clientSecretText.getText().trim()
                );
                shell.close();
            });

            Button cancelButton = new Button(buttons, SWT.PUSH);
            cancelButton.setText("Cancel");
            cancelButton.setLayoutData(new GridData(80, SWT.DEFAULT));
            cancelButton.addListener(SWT.Selection, e -> shell.close());

            shell.pack();
            shell.open();

            Display display = parent.getDisplay();
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }

            return result;
        }
    }
}
