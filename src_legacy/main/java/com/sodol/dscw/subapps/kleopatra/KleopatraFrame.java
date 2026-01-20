package com.sodol.dscw.subapps.kleopatra;

import com.sodol.dscw.*;
import com.sodol.dscw.ui.IconCache;
import com.sodol.dscw.swt.DS_SashForm;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.shared.BlurbDialog;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Kleopatra frame - Claude API chat client.
 *
 * Layout: Vertical split
 * - Left: Chat panel (HTML) + input area
 * - Right: Logs panel (HTML) showing API requests/responses
 */
public class KleopatraFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    private KleopatraFrameSettings settings;
    private int instanceNumber;
    private PanelName defaultPanel = PanelName.CENTER_LEFT;

    // UI components
    private DS_SashForm mainSash;
    private Browser chatBrowser;
    private Browser logsBrowser;
    private Text inputText;
    private Text systemPromptText;
    private Combo modelCombo;
    private Button sendButton;
    private Label statusLabel;
    private Label statsLabel;

    // Current model selection
    private ModelInfo selectedModel;

    // State
    private final ClaudeApiClient apiClient = new ClaudeApiClient();
    private final UsageTracker usageTracker = new UsageTracker();
    private final List<ChatMessage> messages = new ArrayList<>();
    private final List<ApiExchange> exchanges = new ArrayList<>();
    private final List<KleopatraHistoryDialog.HistoryEntry> sentHistory = new ArrayList<>();
    private String attachedFileContent = null;
    private String attachedFileName = null;
    private String sendKeyMode = "ctrl_enter";
    private int contextUsedTokens = 0;  // Cumulative input tokens

    // Context window size by model (in tokens)
    private static final int CONTEXT_WINDOW_SIZE = 200_000;

    // Icons for buttons
    private Image sendIcon;
    private Image historyIcon;
    private Image blurbIcon;
    private Image exportIcon;
    private Button blurbButton;  // Need reference for positioning dialog

    public KleopatraFrame(Subapp owner) {
        super(owner);
    }

    public int getInstanceNumber() {
        return instanceNumber;
    }

    public void setInstanceNumber(int instanceNumber) {
        this.instanceNumber = instanceNumber;
    }

    public void setDefaultPanel(PanelName defaultPanel) {
        this.defaultPanel = defaultPanel;
    }

    @Override
    public FrameId getId() {
        return FrameId.of(KleopatraSubapp.class, KleopatraFrame.class, String.valueOf(instanceNumber));
    }

    @Override
    public String getTitle() {
        return "Kleopatra #" + instanceNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return defaultPanel;
    }

    @Override
    public void saveInnerUISettings() {
        // Save sash weights
        if (mainSash != null && !mainSash.isDisposed()) {
            int[] weights = mainSash.getWeights();
            settings.setChatSashWeight(weights[0]);
            settings.setLogSashWeight(weights[1]);
        }

        // Save system prompt
        if (systemPromptText != null && !systemPromptText.isDisposed()) {
            settings.setSystemPrompt(systemPromptText.getText());
        }

        // Save send key mode
        settings.setSendKeyMode(sendKeyMode);

        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new KleopatraFrameSettings();
        settings.setInstanceId(String.valueOf(instanceNumber));
        AppSettings2.load(settings);

        log.info("Creating Kleopatra frame #{}", instanceNumber);
        setLayout(new FillLayout());

        // Load settings
        loadSettings();

        // Load button icons
        loadIcons();

        // Main horizontal sash: chat (left) | logs (right)
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);

        // Left side: Chat area
        createChatPanel(mainSash);

        // Right side: Logs area
        createLogsPanel(mainSash);

        // Set tab icon
        Image icon = this.getApp().getIconCache().get(IconCache.KLEOPATRA);
        if (icon != null) {
            setTabIcon(icon);
        }

        // Initial weights: 70% chat, 30% logs
        mainSash.setWeights(new int[]{70, 30});

        // Load API key and sync model
        boolean keyLoaded = apiClient.loadApiKey();
        apiClient.setModel(selectedModel.id());
        usageTracker.setModelInfo(selectedModel);
        if (keyLoaded) {
            addInfoExchange("API key loaded. Model: " + selectedModel.displayName());
        } else {
            addInfoExchange("ERROR: API key not found. Create ~/.claude_api_key with your Anthropic API key.");
        }

        // Restore system prompt
        String savedPrompt = settings.getSystemPrompt();
        if (savedPrompt != null && !savedPrompt.isEmpty() && systemPromptText != null) {
            systemPromptText.setText(savedPrompt);
        }

        // Restore sash weights
        mainSash.setWeights(new int[]{settings.getChatSashWeight(), settings.getLogSashWeight()});

        // Dispose icons on close
        addDisposeListener(e -> disposeIcons());

        renderChat();
        renderLogs();
    }

    private void loadSettings() {
        // Load send key mode
        String savedSendKeyMode = settings.getSendKeyMode();
        if (savedSendKeyMode != null && !savedSendKeyMode.isEmpty()) {
            sendKeyMode = savedSendKeyMode;
        }
    }

    private void loadIcons() {
        Display display = getDisplay();
        Path wd = this.getApp().getWorkingDirectory();

        // Load icons, crop transparent borders for Windows icons, then scale to 24x24
        try {
            Path sendIconPath = wd.resolve("data/win_icons/WindowsXPMail.png");
            Path historyIconPath = wd.resolve("data/win_icons/WindowsXPMyRecentDocuments.png");
            Path blurbIconPath = wd.resolve("data/google_icons/10_communication/comment.png");
            Path exportIconPath = wd.resolve("data/google_icons/05_common_actions/download.png");

            org.eclipse.swt.graphics.ImageData sendData = cropTransparentBorders(
                    new org.eclipse.swt.graphics.ImageData(sendIconPath.toString()));
            org.eclipse.swt.graphics.ImageData historyData = cropTransparentBorders(
                    new org.eclipse.swt.graphics.ImageData(historyIconPath.toString()));
            org.eclipse.swt.graphics.ImageData blurbData =
                    new org.eclipse.swt.graphics.ImageData(blurbIconPath.toString());
            org.eclipse.swt.graphics.ImageData exportData =
                    new org.eclipse.swt.graphics.ImageData(exportIconPath.toString());

            sendIcon = new Image(display, sendData.scaledTo(24, 24));
            historyIcon = new Image(display, historyData.scaledTo(24, 24));
            blurbIcon = new Image(display, blurbData.scaledTo(24, 24));
            exportIcon = new Image(display, exportData.scaledTo(24, 24));
        } catch (Exception e) {
            log.warn("Failed to load some icons: {}", e.getMessage());
        }
    }

    /**
     * Crop transparent borders from an image.
     * Finds the bounding box of non-transparent pixels and returns cropped data.
     */
    private org.eclipse.swt.graphics.ImageData cropTransparentBorders(org.eclipse.swt.graphics.ImageData data) {
        int minX = data.width, minY = data.height, maxX = 0, maxY = 0;

        for (int y = 0; y < data.height; y++) {
            for (int x = 0; x < data.width; x++) {
                int alpha = data.getAlpha(x, y);
                if (alpha > 0) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }

        if (minX > maxX || minY > maxY) {
            return data; // No non-transparent pixels found
        }

        int newWidth = maxX - minX + 1;
        int newHeight = maxY - minY + 1;

        org.eclipse.swt.graphics.ImageData cropped = new org.eclipse.swt.graphics.ImageData(
                newWidth, newHeight, data.depth, data.palette);

        for (int y = 0; y < newHeight; y++) {
            for (int x = 0; x < newWidth; x++) {
                cropped.setPixel(x, y, data.getPixel(minX + x, minY + y));
                cropped.setAlpha(x, y, data.getAlpha(minX + x, minY + y));
            }
        }

        return cropped;
    }

    private void disposeIcons() {
        if (sendIcon != null && !sendIcon.isDisposed()) sendIcon.dispose();
        if (historyIcon != null && !historyIcon.isDisposed()) historyIcon.dispose();
        if (blurbIcon != null && !blurbIcon.isDisposed()) blurbIcon.dispose();
        if (exportIcon != null && !exportIcon.isDisposed()) exportIcon.dispose();
    }

    // =========================================================================
    // Chat Panel
    // =========================================================================

    private void createChatPanel(Composite parent) {
        Composite chatArea = new Composite(parent, SWT.NONE);
        chatArea.setLayout(new GridLayout(1, false));

        // Chat browser (fills space)
        chatBrowser = new Browser(chatArea, SWT.EDGE);
        chatBrowser.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // System prompt area (collapsible)
        createSystemPromptArea(chatArea);

        // Input area
        createInputArea(chatArea);
    }

    private void createSystemPromptArea(Composite parent) {
        // Area for model selector and system prompt
        Composite sysArea = new Composite(parent, SWT.NONE);
        sysArea.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        sysArea.setLayout(new GridLayout(4, false));

        // Model selector
        Label modelLabel = new Label(sysArea, SWT.NONE);
        modelLabel.setText("Model:");

        modelCombo = new Combo(sysArea, SWT.DROP_DOWN | SWT.READ_ONLY);
        modelCombo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Populate model dropdown
        List<ModelInfo> models = ModelRegistry.getAllModels();
        for (ModelInfo model : models) {
            modelCombo.add(model.getDropdownLabel());
        }

        // Restore saved model or use default
        String savedModelId = settings.getSelectedModel();
        selectedModel = ModelRegistry.getModelById(savedModelId);
        if (selectedModel == null) {
            selectedModel = ModelRegistry.getDefaultModel();
        }

        // Select the current model in dropdown
        int selectedIndex = models.indexOf(selectedModel);
        if (selectedIndex >= 0) {
            modelCombo.select(selectedIndex);
        }

        // Handle model selection change
        modelCombo.addListener(SWT.Selection, e -> {
            int idx = modelCombo.getSelectionIndex();
            if (idx >= 0 && idx < models.size()) {
                selectedModel = models.get(idx);
                apiClient.setModel(selectedModel.id());
                usageTracker.setModelInfo(selectedModel);

                // Save model selection
                settings.setSelectedModel(selectedModel.id());

                log.info("Model changed to: {} ({})", selectedModel.displayName(), selectedModel.id());
                addInfoExchange("Model changed to: " + selectedModel.displayName());
                renderLogs();
            }
        });

        // System prompt label
        Label sysLabel = new Label(sysArea, SWT.NONE);
        sysLabel.setText("System prompt:");

        // System prompt text (fills remaining width)
        systemPromptText = new Text(sysArea, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData sysGd = new GridData(SWT.FILL, SWT.TOP, true, false);
        sysGd.heightHint = 50;
        systemPromptText.setLayoutData(sysGd);
        systemPromptText.setMessage("Optional system prompt...");
        systemPromptText.setFont(this.getApp().getAppFont());
    }

    private void createInputArea(Composite parent) {
        Composite inputArea = new Composite(parent, SWT.NONE);
        inputArea.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));
        inputArea.setLayout(new GridLayout(2, false));

        // Left: Text input + file button row
        Composite leftSide = new Composite(inputArea, SWT.NONE);
        leftSide.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        leftSide.setLayout(new GridLayout(1, false));

        // Text input (multi-line)
        inputText = new Text(leftSide, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData inputGd = new GridData(SWT.FILL, SWT.FILL, true, true);
        inputGd.heightHint = 60;
        inputText.setLayoutData(inputGd);
        inputText.setMessage(getSendKeyHint());
        inputText.setFont(this.getApp().getAppFont());

        // Send key handling
        inputText.addListener(SWT.KeyDown, e -> {
            if (shouldSend(e)) {
                e.doit = false;
                sendMessage();
            }
        });

        // File attach row
        Composite fileRow = new Composite(leftSide, SWT.NONE);
        fileRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        fileRow.setLayout(new GridLayout(2, false));

        Button fileButton = new Button(fileRow, SWT.PUSH);
        fileButton.setText("+ File");
        fileButton.setToolTipText("Attach a text file");
        fileButton.addListener(SWT.Selection, e -> attachFile());

        // Context usage label (inline with file button)
        Label contextLabel = new Label(fileRow, SWT.NONE);
        contextLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        contextLabel.setText(getContextUsageText());
        // Store reference to update later
        contextLabel.setData("contextLabel", Boolean.TRUE);

        // Right: 2x2 button grid
        Composite buttonGrid = new Composite(inputArea, SWT.NONE);
        buttonGrid.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttonGrid.setLayout(new GridLayout(2, true));

        // Row 1: Send, History
        sendButton = new Button(buttonGrid, SWT.PUSH);
        if (sendIcon != null) {
            sendButton.setImage(sendIcon);
        } else {
            sendButton.setText("Send");
        }
        sendButton.setToolTipText("Send message (" + getSendKeyLabel() + ")");
        sendButton.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        sendButton.addListener(SWT.Selection, e -> sendMessage());

        Button historyButton = new Button(buttonGrid, SWT.PUSH);
        if (historyIcon != null) {
            historyButton.setImage(historyIcon);
        } else {
            historyButton.setText("Hist");
        }
        historyButton.setToolTipText("Sent message history");
        historyButton.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        historyButton.addListener(SWT.Selection, e -> showHistory());

        // Row 2: Blurb, Export
        blurbButton = new Button(buttonGrid, SWT.PUSH);
        if (blurbIcon != null) {
            blurbButton.setImage(blurbIcon);
        } else {
            blurbButton.setText("Blurb");
        }
        blurbButton.setToolTipText("Insert saved text snippet");
        blurbButton.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        blurbButton.addListener(SWT.Selection, e -> showBlurbs());

        Button exportButton = new Button(buttonGrid, SWT.PUSH);
        if (exportIcon != null) {
            exportButton.setImage(exportIcon);
        } else {
            exportButton.setText("Export");
        }
        exportButton.setToolTipText("Export conversation");
        exportButton.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        exportButton.addListener(SWT.Selection, e -> showExport());

        // Status bar with two parts: status message and usage stats
        Composite statusBar = new Composite(parent, SWT.NONE);
        statusBar.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));
        statusBar.setLayout(new GridLayout(2, false));

        // Status label (left side - messages, errors)
        statusLabel = new Label(statusBar, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("");
        statusLabel.setFont(this.getApp().getAppFont());

        // Stats label (right side - token/cost counters + context)
        statsLabel = new Label(statusBar, SWT.NONE);
        statsLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        statsLabel.setFont(this.getApp().getAppFont());
        updateStatsLabel();
    }

    private boolean shouldSend(Event e) {
        return switch (sendKeyMode) {
            case "ctrl_enter" -> e.keyCode == SWT.CR && (e.stateMask & SWT.CTRL) != 0;
            case "shift_enter" -> e.keyCode == SWT.CR && (e.stateMask & SWT.SHIFT) != 0;
            case "enter" -> e.keyCode == SWT.CR && e.stateMask == 0;
            default -> e.keyCode == SWT.CR && (e.stateMask & SWT.CTRL) != 0;
        };
    }

    private String getSendKeyHint() {
        return switch (sendKeyMode) {
            case "shift_enter" -> "Type your message... (Shift+Enter to send)";
            case "enter" -> "Type your message... (Enter to send)";
            default -> "Type your message... (Ctrl+Enter to send)";
        };
    }

    private String getSendKeyLabel() {
        return switch (sendKeyMode) {
            case "shift_enter" -> "Shift+Enter";
            case "enter" -> "Enter";
            default -> "Ctrl+Enter";
        };
    }

    private String getContextUsageText() {
        if (contextUsedTokens == 0) {
            return "";
        }
        double percent = (contextUsedTokens * 100.0) / CONTEXT_WINDOW_SIZE;
        return String.format("Context: %s / 200K (%.1f%%)",
                UsageTracker.formatTokens(contextUsedTokens), percent);
    }

    // =========================================================================
    // Dialogs
    // =========================================================================

    private void showHistory() {
        KleopatraHistoryDialog dialog = new KleopatraHistoryDialog(getShell(), this.getApp(), sentHistory);
        dialog.open();
    }

    private void showBlurbs() {
        Point buttonLoc = blurbButton.toDisplay(0, 0);
        BlurbDialog dialog = new BlurbDialog(getShell(), buttonLoc, this.getApp());
        String content = dialog.open();
        if (content != null) {
            insertAtCursor(content);
        }
    }

    private void showExport() {
        KleopatraExportDialog dialog = new KleopatraExportDialog(getShell(), this.getApp(), messages);
        dialog.open();
    }

    private void insertAtCursor(String text) {
        if (inputText == null || inputText.isDisposed()) return;
        int pos = inputText.getCaretPosition();
        String current = inputText.getText();
        String newText = current.substring(0, pos) + text + current.substring(pos);
        inputText.setText(newText);
        inputText.setSelection(pos + text.length());
        inputText.setFocus();
    }

    // =========================================================================
    // Stats Display
    // =========================================================================

    /**
     * Update the stats label with session and month totals.
     * Format: "Context: 12K/200K | Session: 1.2K/$0.002 | Month: 45K/$0.05"
     */
    private void updateStatsLabel() {
        if (statsLabel == null || statsLabel.isDisposed()) return;

        StringBuilder sb = new StringBuilder();

        // Context usage (only if used)
        if (contextUsedTokens > 0) {
            double percent = (contextUsedTokens * 100.0) / CONTEXT_WINDOW_SIZE;
            sb.append(String.format("Ctx: %s/200K (%.0f%%)",
                    UsageTracker.formatTokens(contextUsedTokens), percent));
        }

        // Session stats
        int sessIn = usageTracker.getSessionInputTokens();
        int sessOut = usageTracker.getSessionOutputTokens();
        if (sessIn > 0 || sessOut > 0) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append("Sess: ");
            sb.append(UsageTracker.formatTokens(sessIn + sessOut));
            sb.append("/");
            sb.append(UsageTracker.formatCost(usageTracker.getSessionCost()));
        }

        // Month stats
        int monthIn = usageTracker.getMonthInputTokens();
        int monthOut = usageTracker.getMonthOutputTokens();
        if (monthIn > 0 || monthOut > 0) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append("Mo: ");
            sb.append(UsageTracker.formatTokens(monthIn + monthOut));
            sb.append("/");
            sb.append(UsageTracker.formatCost(usageTracker.getMonthCost()));
        }

        statsLabel.setText(sb.toString());
        statsLabel.getParent().layout(true);
    }

    // =========================================================================
    // Logs Panel
    // =========================================================================

    private void createLogsPanel(Composite parent) {
        logsBrowser = new Browser(parent, SWT.EDGE);
    }

    // =========================================================================
    // File Attachment
    // =========================================================================

    private void attachFile() {
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setText("Attach Text File");
        dialog.setFilterExtensions(new String[]{"*.txt", "*.md", "*.java", "*.py", "*.js", "*.json", "*.xml", "*.html", "*.css", "*.*"});
        dialog.setFilterNames(new String[]{"Text Files", "Markdown", "Java", "Python", "JavaScript", "JSON", "XML", "HTML", "CSS", "All Files"});

        String filePath = dialog.open();
        if (filePath != null) {
            try {
                attachedFileContent = Files.readString(Path.of(filePath));
                attachedFileName = Path.of(filePath).getFileName().toString();
                statusLabel.setText("Attached: " + attachedFileName + " (" + attachedFileContent.length() + " chars)");
                log.info("Attached file: {} ({} chars)", attachedFileName, attachedFileContent.length());
            } catch (IOException e) {
                statusLabel.setText("Error reading file: " + e.getMessage());
                log.error("Failed to read file: {}", e.getMessage());
            }
        }
    }

    // =========================================================================
    // Send Message
    // =========================================================================

    private void sendMessage() {
        String text = inputText.getText().trim();
        if (text.isEmpty() && attachedFileContent == null) {
            return;
        }

        // Build message content
        StringBuilder content = new StringBuilder();
        if (attachedFileContent != null) {
            content.append("File: ").append(attachedFileName).append("\n");
            content.append("```\n").append(attachedFileContent).append("\n```\n\n");
            attachedFileContent = null;
            attachedFileName = null;
            statusLabel.setText("");
        }
        content.append(text);

        String messageContent = content.toString();

        // Add to sent history
        sentHistory.add(new KleopatraHistoryDialog.HistoryEntry(messageContent));

        messages.add(ChatMessage.user(messageContent));
        inputText.setText("");
        renderChat();

        // Disable send button during request
        sendButton.setEnabled(false);
        statusLabel.setText("Sending...");

        // Get system prompt
        String systemPrompt = systemPromptText.getText().trim();
        if (systemPrompt.isEmpty()) {
            systemPrompt = null;
        }

        final String finalSystemPrompt = systemPrompt;

        // Send in background thread
        new DSThread(this, () -> {
            ClaudeApiClient.ApiResponse response = apiClient.sendMessage(messages, finalSystemPrompt);

            Display.getDefault().asyncExec(() -> {
                sendButton.setEnabled(true);

                if (response.isSuccess()) {
                    messages.add(ChatMessage.assistant(response.content()));

                    // Record usage and update display
                    usageTracker.recordUsage(response.inputTokens(), response.outputTokens());

                    // Track context usage (cumulative input tokens)
                    contextUsedTokens = response.inputTokens();

                    statusLabel.setText(String.format("Last: %d in, %d out | %dms",
                            response.inputTokens(), response.outputTokens(), response.durationMs()));
                    updateStatsLabel();

                    addExchange(ApiExchange.success(
                            response.rawRequest(),
                            response.rawResponse(),
                            response.statusCode(),
                            response.durationMs(),
                            response.inputTokens(),
                            response.outputTokens()
                    ));
                } else {
                    statusLabel.setText("Error: " + response.error());
                    addExchange(ApiExchange.error(
                            response.rawRequest(),
                            response.rawResponse(),
                            response.statusCode(),
                            "Error",
                            response.durationMs(),
                            response.error()
                    ));
                }

                renderChat();
                renderLogs();
            });
        }, "API-Call").start();
    }

    // =========================================================================
    // Exchange Management
    // =========================================================================

    private void addExchange(ApiExchange exchange) {
        exchanges.add(exchange);
    }

    private void addInfoExchange(String message) {
        exchanges.add(ApiExchange.info(message));
    }

    // =========================================================================
    // Chat Rendering
    // =========================================================================

    private void renderChat() {
        if (chatBrowser == null || chatBrowser.isDisposed()) return;

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getChatCSS());
        html.append("</style></head><body>\n");

        if (messages.isEmpty()) {
            html.append("<div class='welcome'>Welcome to Kleopatra! Type a message below to start chatting with Claude.</div>\n");
        } else {
            for (ChatMessage msg : messages) {
                String roleClass = "user".equals(msg.role()) ? "user-msg" : "assistant-msg";
                String roleLabel = "user".equals(msg.role()) ? "You" : "Claude";
                html.append("<div class='message ").append(roleClass).append("'>\n");
                html.append("<div class='role'>").append(roleLabel).append("</div>\n");
                html.append("<div class='content'>").append(formatContentForDisplay(msg.content())).append("</div>\n");
                html.append("</div>\n");
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>\n");
        html.append("</body></html>");

        chatBrowser.setText(html.toString());
    }

    /**
     * Format message content for display, collapsing large file attachments.
     */
    private String formatContentForDisplay(String content) {
        if (content == null) return "";

        // Check for file attachment pattern: "File: filename\n```\n...content...\n```"
        int fileIdx = content.indexOf("File: ");
        if (fileIdx == 0) {
            int codeStart = content.indexOf("```\n");
            int codeEnd = content.indexOf("\n```\n\n");
            if (codeStart > 0 && codeEnd > codeStart) {
                // Extract filename and calculate size
                String fileHeader = content.substring(0, codeStart);
                String fileContent = content.substring(codeStart + 4, codeEnd);
                String afterFile = content.substring(codeEnd + 5);

                // Show collapsed file info
                StringBuilder sb = new StringBuilder();
                sb.append("<div class='file-attachment'>");
                sb.append(escapeHtml(fileHeader.trim()));
                sb.append(" (").append(fileContent.length()).append(" chars)");
                sb.append("</div>");

                // Add the rest of the message
                if (!afterFile.trim().isEmpty()) {
                    sb.append(escapeHtml(afterFile));
                }
                return sb.toString();
            }
        }

        return escapeHtml(content);
    }

    private String getChatCSS() {
        return """
            body {
                font-family: 'Segoe UI', Tahoma, sans-serif;
                font-size: 14px;
                margin: 10px;
                background: #f8f9fa;
            }
            .welcome {
                text-align: center;
                color: #666;
                margin-top: 40px;
                font-style: italic;
            }
            .message {
                margin-bottom: 15px;
                padding: 12px;
                border-radius: 8px;
                max-width: 85%;
            }
            .user-msg {
                background: #e3f2fd;
                border: 1px solid #90caf9;
                margin-left: auto;
            }
            .assistant-msg {
                background: #fff;
                border: 1px solid #e0e0e0;
            }
            .role {
                font-weight: bold;
                font-size: 12px;
                color: #666;
                margin-bottom: 5px;
            }
            .content {
                white-space: pre-wrap;
                word-wrap: break-word;
            }
            .file-attachment {
                background: #fff3e0;
                border: 1px solid #ffb74d;
                border-radius: 4px;
                padding: 6px 10px;
                margin-bottom: 8px;
                font-size: 12px;
                color: #e65100;
            }
            """;
    }

    // =========================================================================
    // Logs Rendering (MCPInspectorFrame style)
    // =========================================================================

    private void renderLogs() {
        if (logsBrowser == null || logsBrowser.isDisposed()) return;

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getLogsCSS());
        html.append("</style></head><body>\n");

        // Context usage header
        if (contextUsedTokens > 0) {
            double percent = (contextUsedTokens * 100.0) / CONTEXT_WINDOW_SIZE;
            html.append("<div class='context-header'>");
            html.append(String.format("Context: %s / 200K (%.1f%%)",
                    UsageTracker.formatTokens(contextUsedTokens), percent));
            html.append("</div>\n");
        }

        if (exchanges.isEmpty()) {
            html.append("<div class='info'>API logs will appear here.</div>\n");
        } else {
            for (ApiExchange ex : exchanges) {
                html.append(renderExchange(ex));
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>\n");
        html.append("</body></html>");

        logsBrowser.setText(html.toString());
    }

    private String getLogsCSS() {
        return """
            body {
                font-family: 'Segoe UI', Tahoma, sans-serif;
                font-size: 12px;
                margin: 8px;
                background: #fafafa;
            }
            .context-header {
                background: #e3f2fd;
                border: 1px solid #90caf9;
                border-radius: 4px;
                padding: 6px 10px;
                margin-bottom: 10px;
                font-weight: bold;
                color: #1565c0;
            }
            .exchange {
                margin-bottom: 10px;
                border: 1px solid #ddd;
                border-radius: 6px;
                overflow: hidden;
            }
            .header {
                background: #f0f0f0;
                padding: 6px 10px;
                font-weight: bold;
                border-bottom: 1px solid #ddd;
            }
            .header-success { background: #e8f5e9; }
            .header-error { background: #ffebee; }
            .header-info { background: #fff3e0; }
            .timestamp {
                color: #888;
                font-weight: normal;
                float: right;
            }
            .stats {
                font-weight: normal;
                color: #666;
                margin-left: 10px;
            }
            .body {
                padding: 8px;
            }
            pre {
                background: #f5f5f5;
                border: 1px solid #e0e0e0;
                border-radius: 4px;
                padding: 8px;
                overflow-x: auto;
                font-family: 'Consolas', 'Monaco', monospace;
                font-size: 11px;
                white-space: pre-wrap;
                word-wrap: break-word;
                margin: 4px 0;
                max-height: 200px;
                overflow-y: auto;
            }
            details {
                margin: 4px 0;
            }
            summary {
                cursor: pointer;
                color: #1565c0;
                font-size: 11px;
            }
            .info {
                text-align: center;
                color: #888;
                padding: 20px;
            }
            .json-key { color: #881391; }
            .json-string { color: #1a1aa6; }
            .json-number { color: #1c00cf; }
            .json-boolean { color: #0d22aa; }
            .json-null { color: #808080; }
            """;
    }

    private String renderExchange(ApiExchange ex) {
        if (ex.isInfo()) {
            String headerClass = ex.errorMessage() != null && ex.errorMessage().startsWith("ERROR")
                    ? "header-error" : "header-info";
            return "<div class='exchange'><div class='header " + headerClass + "'>" +
                    escapeHtml(ex.errorMessage()) +
                    "<span class='timestamp'>" + TIME_FMT.format(Instant.ofEpochMilli(ex.timestamp())) + "</span>" +
                    "</div></div>\n";
        }

        String headerClass = ex.isError() ? "header-error" : "header-success";
        StringBuilder sb = new StringBuilder();
        sb.append("<div class='exchange'>\n");
        sb.append("<div class='header ").append(headerClass).append("'>");
        sb.append("HTTP ").append(ex.statusCode());
        if (!ex.isError()) {
            sb.append("<span class='stats'>").append(ex.durationMs()).append("ms | ");
            sb.append(ex.inputTokens()).append(" in, ").append(ex.outputTokens()).append(" out</span>");
        } else {
            sb.append("<span class='stats'>").append(escapeHtml(ex.errorMessage())).append("</span>");
        }
        sb.append("<span class='timestamp'>").append(TIME_FMT.format(Instant.ofEpochMilli(ex.timestamp()))).append("</span>");
        sb.append("</div>\n");

        sb.append("<div class='body'>\n");

        // Request
        if (ex.requestBody() != null) {
            sb.append("<details><summary>Request</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.requestBody())).append("</pre>\n");
            sb.append("</details>\n");
        }

        // Response
        if (ex.responseBody() != null) {
            sb.append("<details><summary>Response</summary>\n");
            sb.append("<pre>").append(highlightJson(ex.responseBody())).append("</pre>\n");
            sb.append("</details>\n");
        }

        sb.append("</div></div>\n");
        return sb.toString();
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("\n", "<br>");
    }

    private String highlightJson(String json) {
        if (json == null) return "";

        // Pretty print first
        try {
            Object parsed = JSON.readValue(json, Object.class);
            json = JSON.writeValueAsString(parsed);
        } catch (Exception ignored) {}

        String escaped = json
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");

        // Simple regex-based highlighting
        escaped = escaped.replaceAll("\"([^\"]+)\"\\s*:", "<span class='json-key'>\"$1\"</span>:");
        escaped = escaped.replaceAll(": \"([^\"]+)\"", ": <span class='json-string'>\"$1\"</span>");
        escaped = escaped.replaceAll(":\\s*(\\d+\\.?\\d*)", ": <span class='json-number'>$1</span>");
        escaped = escaped.replaceAll(":\\s*(true|false)", ": <span class='json-boolean'>$1</span>");
        escaped = escaped.replaceAll(":\\s*null", ": <span class='json-null'>null</span>");

        return escaped;
    }

    @Override
    public void onGlobalFontChanged(Font font) {
        if (statusLabel != null && !statusLabel.isDisposed()) {
            statusLabel.setFont(font);
        }
        if (statsLabel != null && !statsLabel.isDisposed()) {
            statsLabel.setFont(font);
            statsLabel.getParent().layout(true);
        }
        if (inputText != null && !inputText.isDisposed()) {
            inputText.setFont(font);
        }
        if (systemPromptText != null && !systemPromptText.isDisposed()) {
            systemPromptText.setFont(font);
        }
    }

    @Override
    public void handleCloseRequest() {
        KleopatraSubapp subapp = this.getApp().getSubappManager().getSubapp(
            KleopatraSubapp.class.getName(), KleopatraSubapp.class);
        if (subapp != null) {
            subapp.onFrameClosed(this);
        }
        this.getApp().getFrameManager().removeFrame(this);
    }
}
