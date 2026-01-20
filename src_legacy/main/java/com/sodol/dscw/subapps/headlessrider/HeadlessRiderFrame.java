package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.*;
import com.sodol.dscw.shared.BlurbDialog;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderRawLogPanel.LogEntry;
import com.sodol.dscw.subapps.headlessrider.engine.EngineListener;
import com.sodol.dscw.subapps.headlessrider.engine.EngineOptions;
import com.sodol.dscw.subapps.headlessrider.engine.EngineState;
import com.sodol.dscw.subapps.headlessrider.engine.UserQuestion;
import com.sodol.dscw.subapps.headlessrider.engine.HeadlessRiderEngine;
import com.sodol.dscw.subapps.claude.HistoryDialog;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
import com.sodol.dscw.swt.DS_SashForm;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * HeadlessRider frame - thin UI shell for Claude Code headless mode.
 *
 * This frame delegates all business logic to HeadlessRiderEngine.
 * It handles only:
 * - UI creation and layout
 * - Listening to engine events and updating UI
 * - Sash weight persistence
 * - Font management
 * - Dialogs
 *
 * Layout:
 * ┌─────────────────────────────────────────────────┐
 * │ [Project Combo ▼]                      [Run/Stop]│
 * ├──────────────────────────┬──────────────────────┤
 * │                          │                      │
 * │        CHAT              │      RAW LOG         │
 * │   (User + Assistant)     │   (All JSON msgs)    │
 * │                          │                      │
 * ├──────────────────────────┴──────────────────────┤
 * │ [Input area]                           [Buttons]│
 * └─────────────────────────────────────────────────┘
 */
public class HeadlessRiderFrame extends ContentFrame implements EngineListener {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Settings keys for sash weight persistence
    private static final String WEIGHTS_KEY_MAIN = "weights.main";
    private static final String WEIGHTS_KEY_CONTENT = "weights.content";

    private final HeadlessRiderSubapp subapp;

    // Engine (owns all business logic)
    private HeadlessRiderEngine engine;

    // Frame identity
    private HeadlessRiderFrameSettings settings;
    private FrameId frameId;
    private boolean dataLoaded = false;

    // Current selected project config
    private ProjectConfig currentConfig;
    private Path projectPath;

    // Sent message history (UI-only, for history dialog)
    private final List<HistoryDialog.HistoryEntry> sentHistory = new ArrayList<>();

    // Top bar UI
    private Combo projectCombo;
    private Button editProjectsButton;
    private Combo permissionModeCombo;
    private Button runStopButton;

    // Main UI - dual pane
    private DS_SashForm mainSash;
    private DS_SashForm contentSash;
    private HeadlessRiderChatPanel chatPanel;
    private HeadlessRiderRawLogPanel rawLogPanel;
    private HRInputArea hrInputArea;

    // Status indicator
    private Label statusLabel;
    private long thinkingStartTime;
    private Runnable thinkingUpdater;

    // Input font (loaded from settings)
    private Font inputFont;

    // Button icons (disposed on frame close)
    private Image sendIcon;
    private Image historyIcon;
    private Image blurbIcon;
    private Image exportIcon;

    public HeadlessRiderFrame(HeadlessRiderSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
    }

    // =========================================================================
    // Configuration
    // =========================================================================

    public void setFrameId(FrameId frameId) {
        this.frameId = frameId;
    }

    public Path getProjectPath() {
        return projectPath;
    }

    public HeadlessRiderEngine getEngine() {
        return engine;
    }

    // =========================================================================
    // ContentFrame interface
    // =========================================================================

    @Override
    public FrameId getId() {
        return frameId;
    }

    @Override
    public String getTitle() {
        if (currentConfig != null) {
            return currentConfig.getDisplayName();
        }
        return "Headless Rider";
    }

    @Override
    public PanelName getDefaultPanel() {
        return subapp.getDefaultPanel();
    }

    @Override
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new HeadlessRiderFrameSettings();
        settings.setInstanceId(frameId.getSuffix());
        AppSettings2.load(settings);

        setLayout(new GridLayout(1, false));

        // Top bar
        createTopBar(this);

        // Main vertical sash: content area | input area
        mainSash = new DS_SashForm(this, SWT.VERTICAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Content horizontal sash: chat | raw log
        contentSash = new DS_SashForm(mainSash, SWT.HORIZONTAL);

        // Left: Chat panel (Browser-based)
        chatPanel = new HeadlessRiderChatPanel(contentSash);
        chatPanel.setQuestionAnswerListener((toolUseId, selectedLabels) -> {
            rawLogPanel.addEntry(LogEntry.info("Answered: " + String.join(", ", selectedLabels)));
            engine.answerQuestion(toolUseId, selectedLabels);
        });

        // Right: Raw log panel (Browser-based)
        rawLogPanel = new HeadlessRiderRawLogPanel(contentSash);

        // Set horizontal weights (50/50)
        contentSash.setWeights(new int[]{50, 50});

        // Bottom: Input area
        createInputArea(mainSash);

        // Load and apply font (after hrInputArea exists)
        loadAndApplyFont();

        // Set vertical weights (80% content, 20% input)
        mainSash.setWeights(new int[]{80, 20});

        // Restore saved weights (overrides defaults if previously saved)
        restoreSashWeights();

        // Dispose listener
        addDisposeListener(e -> {
            saveSashWeights();
            if (engine != null) {
                engine.removeListener(this);
                engine.terminate();  // Keep session active for resume
            }
            if (inputFont != null && !inputFont.isDisposed()) {
                inputFont.dispose();
            }
            if (sendIcon != null && !sendIcon.isDisposed()) sendIcon.dispose();
            if (historyIcon != null && !historyIcon.isDisposed()) historyIcon.dispose();
            if (blurbIcon != null && !blurbIcon.isDisposed()) blurbIcon.dispose();
            if (exportIcon != null && !exportIcon.isDisposed()) exportIcon.dispose();
        });

        // Set tab icon
        Image icon = this.getApp().getIconCache().get(IconCache.HEADLESS_RIDER, 16);
        if (icon != null) {
            setTabIcon(icon);
        }

        updateUIState();

        log.debug("HeadlessRiderFrame created, frameId={}", frameId);
    }

    /**
     * Initialize the engine. Called after frameId is set.
     */
    private void initializeEngine() {
        if (engine != null) return;

        engine = new HeadlessRiderEngine(frameId.toString(), this);
        engine.addListener(this);

        // Populate chat panel from engine's conversation history
        for (ChatMessage msg : engine.getConversation()) {
            chatPanel.addMessage(msg);
        }

        log.debug("Engine initialized for frameId={}", frameId);
    }

    // =========================================================================
    // EngineListener implementation
    // =========================================================================

    @Override
    public void onStateChanged(EngineState oldState, EngineState newState) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            updateUIState();
            if (newState == EngineState.BUSY) {
                thinkingStartTime = System.currentTimeMillis();
                startThinkingTimer();
            } else {
                stopThinkingTimer();
            }
        });
    }

    @Override
    public void onMessage(ChatMessage message) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> chatPanel.addMessage(message));
    }

    @Override
    public void onRawMessage(String json) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> rawLogPanel.addEntry(LogEntry.jsonIn(json)));
    }

    @Override
    public void onSessionStarted(String sessionId) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            rawLogPanel.addEntry(LogEntry.info("Session started: " + sessionId));
        });
    }

    @Override
    public void onSessionEnded() {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            rawLogPanel.addEntry(LogEntry.info("Session ended"));
        });
    }

    @Override
    public void onError(String error) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            rawLogPanel.addEntry(LogEntry.error(error));
        });
    }

    @Override
    public void onQuestionAsked(UserQuestion question) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            rawLogPanel.addEntry(LogEntry.info("Question: " + question.question()));
            // Show question in chat panel with radio buttons
            chatPanel.showQuestion(question);
        });
    }

    // =========================================================================
    // UI Creation
    // =========================================================================

    private void createTopBar(Composite parent) {
        Composite topBar = new Composite(parent, SWT.NONE);
        topBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        GridLayout layout = new GridLayout(6, false);
        layout.marginHeight = 4;
        layout.marginWidth = 4;
        topBar.setLayout(layout);

        // Project combobox
        projectCombo = new Combo(topBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        GridData comboData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        comboData.widthHint = 250;
        projectCombo.setLayoutData(comboData);
        projectCombo.setToolTipText("Select managed project");
        projectCombo.addListener(SWT.Selection, e -> handleComboSelection());

        // Gear button (edit projects)
        editProjectsButton = new Button(topBar, SWT.PUSH | SWT.FLAT);
        Image gearIcon = this.getApp().getIconCache().get(IconCache.SETTINGS, 16);
        if (gearIcon != null) {
            editProjectsButton.setImage(gearIcon);
        } else {
            editProjectsButton.setText("⚙");
        }
        editProjectsButton.setToolTipText("Manage projects...");
        editProjectsButton.addListener(SWT.Selection, e -> openProjectManager());

        // Spacer to push permission mode and Run/Stop to the right
        Label spacer = new Label(topBar, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Permission mode label
        Label modeLabel = new Label(topBar, SWT.NONE);
        modeLabel.setText("Mode:");

        // Permission mode combo
        permissionModeCombo = new Combo(topBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        permissionModeCombo.setItems("default", "plan", "acceptEdits");
        permissionModeCombo.select(0);
        permissionModeCombo.setToolTipText("Permission mode for Claude Code");
        permissionModeCombo.addListener(SWT.Selection, e -> {
            if (engine != null) {
                engine.setPermissionMode(permissionModeCombo.getText());
            }
        });

        // Run/Stop button
        runStopButton = new Button(topBar, SWT.PUSH);
        runStopButton.setText("Run");
        GridData btnData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        btnData.widthHint = 80;
        runStopButton.setLayoutData(btnData);
        runStopButton.addListener(SWT.Selection, e -> handleRunStop());

        // Initial population
        populateCombo();
    }

    private void createInputArea(Composite parent) {
        Composite inputArea = new Composite(parent, SWT.NONE);
        inputArea.setLayout(new GridLayout(1, false));

        // Status indicator
        statusLabel = new Label(inputArea, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        updateStatusLabel();

        // HRInputArea (text input + buttons)
        hrInputArea = new HRInputArea(inputArea, SWT.NONE, this.getApp());
        hrInputArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        hrInputArea.setSendListener(this::sendMessage);
        hrInputArea.setHistoryButtonListener(e -> showHistory());
        hrInputArea.setBlurbButtonListener(e -> showBlurbs());
        hrInputArea.setExcavateButtonListener(e -> showExport());
    }

    // =========================================================================
    // Font Management
    // =========================================================================

    private void loadAndApplyFont() {
        // Using default font (persistence removed)
        String fontFamily = "Segoe UI";
        int fontSize = 12;

        if (inputFont != null && !inputFont.isDisposed()) {
            inputFont.dispose();
        }

        inputFont = this.getApp().createFont(getDisplay(), fontFamily, fontSize, SWT.NORMAL);
        hrInputArea.applyFont(inputFont);

        log.debug("Input font loaded: {} {} (defaults)", fontFamily, fontSize);
    }

    public void reloadFont() {
        loadAndApplyFont();
        if (!isDisposed() && chatPanel != null && !chatPanel.isDisposed()) {
            chatPanel.refresh();
        }
    }

    // =========================================================================
    // Sash Weight Persistence
    // =========================================================================

    private void saveSashWeights() {
        if (mainSash != null && !mainSash.isDisposed()) {
            int[] weights = mainSash.getWeights();
            settings.setMainSashWeight(weights[0]);
            settings.setInputSashWeight(weights[1]);
        }
        if (contentSash != null && !contentSash.isDisposed()) {
            int[] weights = contentSash.getWeights();
            settings.setChatSashWeight(weights[0]);
            settings.setLogSashWeight(weights[1]);
        }
    }

    private void restoreSashWeights() {
        if (mainSash != null && !mainSash.isDisposed()) {
            mainSash.setWeights(new int[]{settings.getMainSashWeight(), settings.getInputSashWeight()});
        }
        if (contentSash != null && !contentSash.isDisposed()) {
            contentSash.setWeights(new int[]{settings.getChatSashWeight(), settings.getLogSashWeight()});
        }
    }

    // =========================================================================
    // Project Selection
    // =========================================================================

    private void populateCombo() {
        projectCombo.removeAll();

        List<ProjectConfig> projects = subapp.getProjectStore().getAll();

        if (projects.isEmpty()) {
            projectCombo.add("(No projects - click ⚙ to add)");
            projectCombo.select(0);
            return;
        }

        for (ProjectConfig config : projects) {
            String display = config.getDisplayName();
            projectCombo.add(display);
            projectCombo.setData(display, config);
        }

        // Try to restore from currentConfig or settings
        String savedProjectId = currentConfig != null ? currentConfig.id() : settings.getSelectedProject();
        if (savedProjectId != null && !savedProjectId.isEmpty()) {
            for (int i = 0; i < projectCombo.getItemCount(); i++) {
                ProjectConfig cfg = (ProjectConfig) projectCombo.getData(projectCombo.getItem(i));
                if (cfg != null && cfg.id().equals(savedProjectId)) {
                    projectCombo.select(i);
                    handleComboSelection();
                    return;
                }
            }
        }
        projectCombo.select(0);
        handleComboSelection();
    }

    private void handleComboSelection() {
        int idx = projectCombo.getSelectionIndex();
        if (idx < 0) return;

        String selected = projectCombo.getItem(idx);
        ProjectConfig config = (ProjectConfig) projectCombo.getData(selected);

        if (config == null) return;

        selectProject(config);
    }

    public void selectProject(ProjectConfig config) {
        this.currentConfig = config;
        this.projectPath = config.path().toAbsolutePath().normalize();

        // Save selected project
        settings.setSelectedProject(config.id());

        updateUIState();
        updateTabText();
        log.info("Selected project: {} ({})", config.getDisplayName(), projectPath);
    }

    private void openProjectManager() {
        ProjectManagerDialog dialog = new ProjectManagerDialog(getShell(), subapp.getProjectStore());
        dialog.open();
        populateCombo();
    }

    // =========================================================================
    // Actions (delegate to engine)
    // =========================================================================

    private void handleRunStop() {
        if (engine == null) return;

        EngineState state = engine.getState();
        if (state == EngineState.READY || state == EngineState.BUSY) {
            engine.disconnect();
            rawLogPanel.addEntry(LogEntry.info("Process stopped"));
        } else {
            if (projectPath == null) return;
            String systemPrompt = currentConfig != null ? currentConfig.systemPrompt() : null;
            String initialPrompt = currentConfig != null ? currentConfig.initialPrompt() : null;
            if (initialPrompt == null || initialPrompt.isBlank()) {
                initialPrompt = "hi";  // Default initial prompt
            }
            EngineOptions options = new EngineOptions(systemPrompt, "default", null, initialPrompt.trim());
            engine.connect(projectPath, options);
            rawLogPanel.addEntry(LogEntry.info("Working directory: " + projectPath));
        }
        updateUIState();
    }

    private void sendMessage() {
        if (engine == null) return;

        String text = hrInputArea.getText().trim();
        if (text.isEmpty()) return;

        if (engine.getState() != EngineState.READY) {
            rawLogPanel.addEntry(LogEntry.error("Cannot send: engine not ready"));
            return;
        }

        sentHistory.add(new HistoryDialog.HistoryEntry(text));
        int msgId = engine.send(text);

        if (msgId > 0) {
            hrInputArea.clearAndFocus();
            rawLogPanel.addEntry(LogEntry.info("Sent: " + truncate(text, 50)));
        }
    }

    // =========================================================================
    // Session Management (delegate to engine)
    // =========================================================================

    public void newSession() {
        if (engine != null) {
            engine.newSession();
        }
        updateUIState();
    }

    public void closeSession() {
        if (engine != null) {
            engine.closeSession();
        }
        updateUIState();
    }

    public void closeAllPrevious() {
        if (engine != null) {
            engine.clearPreviousSessions();
            // Clear and repopulate chat panel from engine
            chatPanel.clear();
            for (ChatMessage msg : engine.getConversation()) {
                chatPanel.addMessage(msg);
            }
        }
    }

    public void deleteAllSessions() {
        if (engine != null) {
            engine.deleteAllSessions();
            chatPanel.clear();
        }
    }

    // =========================================================================
    // UI State
    // =========================================================================

    private void updateUIState() {
        boolean hasProject = projectPath != null;
        EngineState state = engine != null ? engine.getState() : EngineState.DISCONNECTED;
        boolean isRunning = state == EngineState.READY || state == EngineState.BUSY;

        projectCombo.setEnabled(!isRunning);
        permissionModeCombo.setEnabled(!isRunning);
        runStopButton.setText(isRunning ? "Stop" : "Run");
        runStopButton.setEnabled(hasProject);

        if (hrInputArea != null && !hrInputArea.isDisposed()) {
            hrInputArea.getSendButton().setEnabled(state == EngineState.READY);
        }

        updateStatusLabel();
    }

    private void updateStatusLabel() {
        if (statusLabel == null || statusLabel.isDisposed()) return;

        EngineState state = engine != null ? engine.getState() : EngineState.DISCONNECTED;

        switch (state) {
            case DISCONNECTED, CONNECTING -> {
                statusLabel.setText("⚫ Stopped");
                statusLabel.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
            }
            case BUSY -> {
                long elapsedSec = (System.currentTimeMillis() - thinkingStartTime) / 1000;
                String timeStr = elapsedSec >= 60
                    ? String.format("%d:%02d", elapsedSec / 60, elapsedSec % 60)
                    : elapsedSec + "s";
                statusLabel.setText("🟡 Thinking... " + timeStr);
                statusLabel.setForeground(new Color(180, 130, 0));
            }
            case READY -> {
                statusLabel.setText("🟢 Ready");
                statusLabel.setForeground(new Color(0, 128, 0));
            }
        }
    }

    private void startThinkingTimer() {
        thinkingUpdater = () -> {
            if (!isDisposed() && engine != null && engine.getState() == EngineState.BUSY) {
                updateStatusLabel();
                getDisplay().timerExec(1000, thinkingUpdater);
            }
        };
        getDisplay().timerExec(1000, thinkingUpdater);
    }

    private void stopThinkingTimer() {
        thinkingUpdater = null;
    }

    // =========================================================================
    // ContentFrame Lifecycle
    // =========================================================================

    @Override
    public boolean canClose() {
        if (engine != null && engine.getState() == EngineState.BUSY) {
            MessageBox confirm = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
            confirm.setText("Close Session?");
            confirm.setMessage("Claude is still processing. Close anyway?");
            return confirm.open() == SWT.YES;
        }
        return true;
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            if (!dataLoaded && frameId != null) {
                initializeEngine();
                dataLoaded = true;
            }
            if (subapp != null) {
                subapp.setActiveFrame(this);
            }
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            if (subapp != null) {
                subapp.clearActiveFrameIfThis(this);
            }
        }
    }

    @Override
    public void handleCloseRequest() {
        if (subapp != null) {
            subapp.onFrameClosed(this);
        }
        this.getApp().getFrameManager().removeFrame(this);
    }

    // =========================================================================
    // Dialogs
    // =========================================================================

    private void showHistory() {
        HistoryDialog dialog = new HistoryDialog(getShell(), this.getApp(), sentHistory);
        dialog.open();
    }

    private void showBlurbs() {
        org.eclipse.swt.graphics.Point buttonLoc = hrInputArea.getBlurbButton().toDisplay(0, 0);
        BlurbDialog dialog = new BlurbDialog(getShell(), buttonLoc, this.getApp());
        String content = dialog.open();
        if (content != null) hrInputArea.insertAtCaret(content);
    }

    private void showExport() {
        List<ChatMessage> messages = engine != null ? engine.getConversation() : new ArrayList<>();
        ConversationExportDialog dialog = new ConversationExportDialog(getShell(), messages, this.getApp());
        dialog.open();
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen - 3) + "...";
    }
}
