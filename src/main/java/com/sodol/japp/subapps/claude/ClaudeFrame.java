package com.sodol.japp.subapps.claude;

import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.shared.Blurb;
import com.sodol.japp.shared.BlurbDialog;
import com.sodol.japp.shared.BlurbStore;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.core.swt.DS_SashForm;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Claude content frame with embedded browser for claude.ai,
 * text input area, and message history.
 */
public class ClaudeFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String CLAUDE_URL = "https://claude.ai";

    // ORM-persisted settings
    @DS_ORM protected String frameUuid;
    @DS_ORM protected int browserWeight = 80;
    @DS_ORM protected int inputWeight = 20;
    @DS_ORM protected boolean webInputHidden = false;

    private int displayNumber;
    private PanelName defaultPanel = PanelName.CENTER_LEFT;
    private DS_SashForm sashForm;
    private Browser browser;
    private ClaudeChatInputArea chatInputArea;
    private boolean isActive = false;
    private final List<HistoryDialog.HistoryEntry> history = new ArrayList<>();

    // Input backup
    private static final int BACKUP_INTERVAL_MS = 10_000;
    private String lastBackedUpText = "";
    private boolean backupTimerActive = false;

    /**
     * Create a Claude frame.
     * Call setFrameUuid() and setDisplayNumber() before createContent().
     */
    public ClaudeFrame(Subapp owner) {
        super(owner);
    }

    public String getFrameUuid() {
        return frameUuid;
    }

    public void setFrameUuid(String frameUuid) {
        this.frameUuid = frameUuid;
    }

    public int getDisplayNumber() {
        return displayNumber;
    }

    public void setDisplayNumber(int displayNumber) {
        this.displayNumber = displayNumber;
    }

    public void setDefaultPanel(PanelName defaultPanel) {
        this.defaultPanel = defaultPanel;
    }

    @Override
    public String getTitle() {
        return "Claude #" + displayNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return defaultPanel;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    /**
     * Send the message to Claude.ai.
     */
    private void sendMessage() {
        String message = chatInputArea.getText();
        if (message == null || message.trim().isEmpty()) {
            log.debug("Empty message, not sending");
            return;
        }

        log.info("Sending message ({} chars)", message.length());

        // Add to history
        history.add(new HistoryDialog.HistoryEntry(message));

        // Inject into Claude.ai's input and submit
        boolean success = injectMessage(message);
        if (success) {
            chatInputArea.clearAndFocus();
            log.debug("Message sent successfully");
            // Start polling for processing state
            startProcessingStatePolling();
        } else {
            log.warn("Failed to inject message into Claude.ai");
        }
    }

    /**
     * Stop Claude.ai's response generation.
     */
    private void stopResponse() {
        if (browser == null || browser.isDisposed()) {
            return;
        }

        String script =
            "return (function() {" +
            "  var btn = document.querySelector('button[aria-label=\"Stop response\"]');" +
            "  if (btn) { btn.click(); return 'stopped'; }" +
            "  return 'not found';" +
            "})()";

        try {
            Object result = browser.evaluate(script);
            log.debug("Stop response: {}", result);
            chatInputArea.setProcessingState(false);
        } catch (Exception e) {
            log.warn("Failed to stop response: {}", e.getMessage());
        }
    }

    /**
     * Poll Claude.ai to detect processing state (stop button visible).
     * Only polls when frame is visible and active.
     */
    private void startProcessingStatePolling() {
        if (browser == null || browser.isDisposed()) {
            return;
        }

        // Check immediately and then poll every 500ms
        browser.getDisplay().timerExec(100, this::pollProcessingState);
    }

    private void pollProcessingState() {
        if (browser == null || browser.isDisposed() || chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }

        // Only poll if frame is visible and active
        if (!isVisible() || !isActive) {
            // Frame not active - if we were processing, keep polling but less frequently
            if (chatInputArea.isProcessing()) {
                browser.getDisplay().timerExec(2000, this::pollProcessingState);
            }
            return;
        }

        String script =
            "return (function() {" +
            "  var stopBtn = document.querySelector('button[aria-label=\"Stop response\"]') ||" +
            "                document.querySelector('button[aria-label=\"Stop\"]') ||" +
            "                document.querySelector('button[aria-label=\"Cancel\"]');" +
            "  if (stopBtn) return true;" +
            "  var allBtns = document.querySelectorAll('button');" +
            "  for (var i = 0; i < allBtns.length; i++) {" +
            "    var label = allBtns[i].getAttribute('aria-label') || '';" +
            "    if (label.toLowerCase().includes('stop')) return true;" +
            "  }" +
            "  return false;" +
            "})()";

        try {
            Object result = browser.evaluate(script);
            boolean isProcessing = Boolean.TRUE.equals(result);

            if (isProcessing != chatInputArea.isProcessing()) {
                chatInputArea.setProcessingState(isProcessing);
                log.debug("Processing state changed: {}", isProcessing);
            }

            // Continue polling if still processing
            if (isProcessing) {
                browser.getDisplay().timerExec(500, this::pollProcessingState);
            }
        } catch (Exception e) {
            log.trace("Polling error: {}", e.getMessage());
        }
    }

    /**
     * Inject message into Claude.ai's ProseMirror editor and submit.
     */
    private boolean injectMessage(String message) {
        try {
            // Escape message for JavaScript string
            String escapedMessage = message
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r");

            // Focus editor and insert text via execCommand
            String insertScript =
                "return (function() {" +
                "  var editor = document.querySelector('div.tiptap.ProseMirror');" +
                "  if (!editor) {" +
                "    editor = document.querySelector('[contenteditable=\"true\"]');" +
                "  }" +
                "  if (!editor) {" +
                "    return 'no editor';" +
                "  }" +
                "  editor.focus();" +
                "  var result = document.execCommand('insertText', false, '" + escapedMessage + "');" +
                "  return result ? 'ok' : 'execCommand failed';" +
                "})()";

            Object result = browser.evaluate(insertScript);
            if (!"ok".equals(result)) {
                log.warn("Failed to insert text: {}", result);
                return false;
            }

            // Small delay then click send button
            browser.getDisplay().timerExec(50, this::clickSendButton);

            return true;
        } catch (Exception e) {
            log.error("Failed to inject message: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Click Claude's send button.
     */
    private void clickSendButton() {
        String clickScript =
            "return (function() {" +
            "  try {" +
            "    var btn = document.querySelector('button[aria-label=\"Send message\"]');" +
            "    if (btn && !btn.disabled) {" +
            "      btn.click();" +
            "      return 'clicked';" +
            "    }" +
            "    return 'disabled';" +
            "  } catch (e) {" +
            "    return 'error: ' + e;" +
            "  }" +
            "})()";

        try {
            Object result = browser.evaluate(clickScript);
            if ("clicked".equals(result)) {
                log.debug("Send button clicked");
            } else {
                log.debug("Send button state: {}", result);
            }
        } catch (Exception e) {
            log.error("Failed to click send button: {}", e.getMessage());
        }
    }

    /**
     * Show the message history dialog.
     */
    private void showHistory() {
        HistoryDialog dialog = new HistoryDialog(sashForm.getShell(), getApp(), history);
        dialog.open();
    }

    /**
     * Show the blurbs dialog and insert selected blurb.
     */
    private void showBlurbs() {
        // Check if there's selected text - auto-add as blurb first
        String selectedText = chatInputArea.getInputText().getSelectionText();
        if (selectedText != null && !selectedText.isEmpty()) {
            BlurbStore store = new BlurbStore(getApp());
            List<Blurb> blurbs = new ArrayList<>(store.load());
            Blurb newBlurb = new Blurb(selectedText);
            blurbs.add(newBlurb);
            store.save(blurbs);
            log.info("Auto-added blurb from selection ({} chars)", selectedText.length());
        }

        // Get button's screen location for dialog positioning
        Button blurbButton = chatInputArea.getBlurbButton();
        org.eclipse.swt.graphics.Point buttonLoc = blurbButton.toDisplay(0, 0);

        // Open dialog (will show newly added blurb if any)
        BlurbDialog dialog = new BlurbDialog(sashForm.getShell(), buttonLoc, getApp());
        String content = dialog.open();
        if (content != null) {
            insertBlurb(content);
        }
    }

    /**
     * Insert blurb content at cursor position.
     */
    private void insertBlurb(String text) {
        if (chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }
        chatInputArea.insertAtCaret(text);
        log.debug("Inserted blurb ({} chars)", text.length());
    }

    /**
     * Excavate messages from the current Claude.ai conversation.
     */
    private void excavateMessages() {
        if (browser == null || browser.isDisposed()) {
            log.warn("Browser not available for message excavation");
            return;
        }

        log.info("Excavating messages from conversation");

        String extractScript =
            "return (function(){" +
            "  var msg = document.querySelector('[data-testid=\"user-message\"]');" +
            "  if (!msg) return JSON.stringify({error:'no messages'});" +
            "  var p = msg;" +
            "  for (var i = 0; i < 6; i++) p = p.parentElement;" +
            "  var container = p.parentElement;" +
            "  var result = [];" +
            "  for (var i = 0; i < container.children.length; i++) {" +
            "    var c = container.children[i];" +
            "    var userMsg = c.querySelector('[data-testid=\"user-message\"]');" +
            "    if (userMsg) {" +
            "      result.push({role:'human', text:userMsg.textContent});" +
            "    } else {" +
            "      var replOutputs = c.querySelectorAll('[data-testid=\"repl-output\"]');" +
            "      if (replOutputs.length > 0) {" +
            "        var clone = c.cloneNode(true);" +
            "        clone.querySelectorAll('[data-testid=\"repl-output\"]').forEach(function(el){el.remove();});" +
            "        var t = clone.textContent.trim();" +
            "        t = t.replace(/Presented file[^\\n]*/g, '').trim();" +
            "        t = t.replace(/Image [^\\n]*/gi, '').trim();" +
            "        t = t.replace(/Download\\s*$/gm, '').trim();" +
            "        t = t.replace(/\\d+ steps?\\s*/gi, '').trim();" +
            "        if (t && t.length > 20 && !t.startsWith('Claude is AI'))" +
            "          result.push({role:'assistant', text:t});" +
            "      } else {" +
            "        var t = c.textContent.trim();" +
            "        if (t && t.length > 20 && !t.startsWith('Claude is AI'))" +
            "          result.push({role:'assistant', text:t});" +
            "      }" +
            "    }" +
            "  }" +
            "  return JSON.stringify(result);" +
            "})()";

        try {
            Object result = browser.evaluate(extractScript);
            if (result == null) {
                log.warn("Extraction script returned null");
                return;
            }

            String jsonResult = result.toString();
            log.debug("Extraction result: {} chars", jsonResult.length());

            // Parse JSON using Jackson
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(jsonResult);

            // Check for error
            if (root.has("error")) {
                log.warn("Extraction error: {}", root.get("error").asText());
                return;
            }

            // Parse messages
            List<ExcavatedMessagesDialog.MessageEntry> messages = new ArrayList<>();
            if (root.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode node : root) {
                    String role = node.get("role").asText();
                    String text = node.get("text").asText();
                    messages.add(new ExcavatedMessagesDialog.MessageEntry(role, text));
                }
            }

            log.info("Excavated {} messages", messages.size());

            // Show dialog
            ExcavatedMessagesDialog dialog = new ExcavatedMessagesDialog(sashForm.getShell(), messages, getApp());
            dialog.open();

        } catch (Exception e) {
            log.error("Failed to excavate messages: {}", e.getMessage());
        }
    }

    /**
     * Toggle visibility of the original Claude.ai input area in the browser.
     */
    private void toggleWebInputArea() {
        if (browser == null || browser.isDisposed()) {
            log.warn("Browser not available for toggle");
            return;
        }

        webInputHidden = !webInputHidden;

        String script = webInputHidden
            ? getHideWebInputScript()
            : getShowWebInputScript();

        try {
            Object result = browser.evaluate(script);
            if ("not found".equals(result)) {
                log.warn("Could not find web input area to toggle");
                webInputHidden = !webInputHidden;
                return;
            }
            chatInputArea.setWebInputHidden(webInputHidden);
            log.debug("Web input area {}", webInputHidden ? "hidden" : "shown");
        } catch (Exception e) {
            log.warn("Failed to toggle web input area: {}", e.getMessage());
            webInputHidden = !webInputHidden;
        }
    }

    private String getHideWebInputScript() {
        return "return (function() {" +
               "  var editor = document.querySelector('div.tiptap.ProseMirror');" +
               "  if (!editor) return 'not found';" +
               "  var container = editor;" +
               "  for (var i = 0; i < 8; i++) {" +
               "    container = container.parentElement;" +
               "    if (!container) return 'not found';" +
               "    var style = window.getComputedStyle(container);" +
               "    if (style.position === 'sticky' || container.tagName === 'FORM') break;" +
               "  }" +
               "  container.dataset.dsOriginalStyles = JSON.stringify({" +
               "    opacity: container.style.opacity || ''," +
               "    position: container.style.position || ''," +
               "    height: container.style.height || ''," +
               "    pointerEvents: container.style.pointerEvents || ''" +
               "  });" +
               "  container.style.opacity = '0';" +
               "  container.style.position = 'absolute';" +
               "  container.style.height = '1px';" +
               "  container.style.pointerEvents = 'none';" +
               "  return 'hidden';" +
               "})()";
    }

    private String getShowWebInputScript() {
        return "return (function() {" +
               "  var editor = document.querySelector('div.tiptap.ProseMirror');" +
               "  if (!editor) return 'not found';" +
               "  var container = editor;" +
               "  for (var i = 0; i < 8; i++) {" +
               "    container = container.parentElement;" +
               "    if (!container) return 'not found';" +
               "    if (container.dataset.dsOriginalStyles) break;" +
               "  }" +
               "  var orig = JSON.parse(container.dataset.dsOriginalStyles || '{}');" +
               "  container.style.opacity = orig.opacity || '';" +
               "  container.style.position = orig.position || '';" +
               "  container.style.height = orig.height || '';" +
               "  container.style.pointerEvents = orig.pointerEvents || '';" +
               "  return 'shown';" +
               "})()";
    }

    @Override
    public void saveInnerUISettings() {
        // Copy current sash weights to settings
        if (sashForm != null && !sashForm.isDisposed()) {
            int[] weights = sashForm.getWeights();
            if (weights.length == 2) {
                browserWeight = weights[0];
                inputWeight = weights[1];
            }
        }
        saveCfg();
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        boolean becameHidden = (newState == FrameState.STAGING || newState == FrameState.ROUTED_BACKGROUND)
                && (oldState == FrameState.ROUTED_FOREGROUND || oldState == FrameState.ACTIVE_FOCUS);

        if (becameVisible) {
            log.trace("Claude frame activated");
            isActive = true;

            // Check if browser lost its content (happens when control is reparented)
            if (browser == null || browser.isDisposed()) {
                log.trace("Browser is null or disposed");
                return;
            }

            String currentUrl = browser.getUrl();
            log.trace("Browser current URL: '{}'", currentUrl);

            if (currentUrl == null || currentUrl.isEmpty() || "about:blank".equals(currentUrl)) {
                log.info("Browser content lost, re-navigating to {}", CLAUDE_URL);
                browser.setUrl(CLAUDE_URL);
            }
        } else if (becameHidden) {
            log.debug("Claude frame deactivated");
            isActive = false;
            // Unregister as snippet target when frame is deactivated
            if (SnippetsFrame.getSnippetTarget() == this) {
                SnippetsFrame.registerSnippetTarget(null);
            }
        }
    }

    @Override
    public void onAppConfigChanged() {
        if (chatInputArea != null && !chatInputArea.isDisposed()) {
            FontDataCfg editorFontCfg = getApp().getDefaultEditorFontDataCfg();
            if (editorFontCfg != null) {
                Font font = Global_UI_Utils.createFont(editorFontCfg.toFontData());
                chatInputArea.applyFont(font);
            }
        }
    }

    @Override
    public void handleCloseRequest() {
        ClaudeSubapp subapp = (ClaudeSubapp) getOwnerSubapp();
        subapp.onFrameClosed(this);
        getApp().removeFrame(this);
    }

    /**
     * Set the send key mode. Called by ClaudeSubapp when setting changes.
     */
    public void setSendKeyMode(String mode) {
        if (chatInputArea != null && !chatInputArea.isDisposed()) {
            chatInputArea.setSendKeyMode(mode);
        }
    }

    @Override
    public boolean acceptsSnippets() {
        return true;
    }

    @Override
    public void insertSnippet(String text) {
        if (chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }
        chatInputArea.insertAtCaret(text);
        log.debug("Inserted snippet ({} chars)", text.length());
    }

    @Override
    public void createContent() {
        log.info("Creating Claude frame");

        // Set WebView2 data directory before creating Browser
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null) {
            Path dataDir = Path.of(localAppData, "DS_ClaudeClient", "WebView2");
            System.setProperty("org.eclipse.swt.browser.EdgeDataDir", dataDir.toString());
            log.info("Set browser data directory: {}", dataDir);
        }

        // Create vertical SashForm (browser on top, input area on bottom)
        sashForm = new DS_SashForm(this, SWT.VERTICAL);

        // Browser - wrap in try-catch for WebView2 initialization errors
        try {
            browser = new Browser(sashForm, SWT.EDGE);
        } catch (org.eclipse.swt.SWTError e) {
            log.error("Failed to create WebView2 browser: {} (code={})", e.getMessage(), e.code);
            if (e.code == SWT.ERROR_NOT_IMPLEMENTED) {
                log.error("WebView2 runtime not found or not properly configured");
            }
            throw e;
        }

        // Log page load events
        browser.addProgressListener(new org.eclipse.swt.browser.ProgressListener() {
            @Override
            public void changed(org.eclipse.swt.browser.ProgressEvent event) {
            }
            @Override
            public void completed(org.eclipse.swt.browser.ProgressEvent event) {
                log.info("Page loaded: {}", browser.getUrl());
            }
        });

        browser.setUrl(CLAUDE_URL);
        log.info("Browser created, navigating to {}", CLAUDE_URL);

        // ChatInputArea (text input + buttons)
        chatInputArea = new ClaudeChatInputArea(sashForm, SWT.NONE, getApp());
        chatInputArea.setSendListener(this::sendMessage);
        chatInputArea.setStopListener(this::stopResponse);
        chatInputArea.setHistoryButtonListener(e -> showHistory());
        chatInputArea.setBlurbButtonListener(e -> showBlurbs());
        chatInputArea.setExcavateButtonListener(e -> excavateMessages());
        chatInputArea.setToggleListener(this::toggleWebInputArea);

        // Apply send key mode from subapp settings
        ClaudeSubapp subapp = (ClaudeSubapp) getOwnerSubapp();
        chatInputArea.setSendKeyMode(subapp.getSendKeyMode());

        // Register as snippet target when input gains focus
        chatInputArea.getInputText().addListener(SWT.FocusIn, e -> {
            SnippetsFrame.registerSnippetTarget(this);
        });

        // Load tab icon and apply to tab
        tabIcon = getApp().getIconCache().get(IconCache.SPARK);
        if (tabIcon != null) {
            setTabIcon(tabIcon);
        }

        // Set weights from settings
        sashForm.setWeights(new int[]{browserWeight, inputWeight});

        // Set fill layout so sashForm fills the frame
        setLayout(new org.eclipse.swt.layout.FillLayout());

        // Input backup: start timer on focus, stop on focus lost
        chatInputArea.getInputText().addListener(SWT.FocusIn, e -> startBackupTimer());
        chatInputArea.getInputText().addListener(SWT.FocusOut, e -> stopBackupTimer());
    }

    // =========================================================================
    // Input Backup
    // =========================================================================

    private void startBackupTimer() {
        if (backupTimerActive) return;
        backupTimerActive = true;
        scheduleBackupCheck();
        log.trace("Input backup timer started");
    }

    private void stopBackupTimer() {
        backupTimerActive = false;
        log.trace("Input backup timer stopped");
    }

    private void scheduleBackupCheck() {
        if (!backupTimerActive || isDisposed()) return;
        getDisplay().timerExec(BACKUP_INTERVAL_MS, this::checkAndBackupInput);
    }

    private void checkAndBackupInput() {
        if (!backupTimerActive || isDisposed() || chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }

        String currentText = chatInputArea.getText();
        if (currentText != null && !currentText.isEmpty() && !currentText.equals(lastBackedUpText)) {
            saveInputBackup(currentText);
            lastBackedUpText = currentText;
        }

        scheduleBackupCheck();
    }

    private void saveInputBackup(String text) {
        try {
            Path backupDir = getApp().getWorkingDirectory().resolve("data_runtime").resolve("claude_input_backup");
            Files.createDirectories(backupDir);

            String timestamp = LocalDateTime.now().format(Globals.FILENAME_TIMESTAMP_FORMAT);
            Path backupFile = backupDir.resolve(timestamp + ".txt");

            Files.writeString(backupFile, text);
            log.trace("Input backed up to {}", backupFile.getFileName());
        } catch (IOException e) {
            log.warn("Failed to backup input: {}", e.getMessage());
        }
    }
}
