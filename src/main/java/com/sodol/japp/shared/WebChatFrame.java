package com.sodol.japp.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.Global_UI_Utils;
import com.sodol.japp.core.Globals;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.core.swt.DS_SashForm;
import com.sodol.japp.debug_api.DebugApiServer;
import com.sodol.japp.debug_api.DebuggableFrame;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Base for content frames that drive a web chat site inside an embedded WebView2.
 *
 * <p>Layout: a read-only URL bar on top, then a vertical sash whose upper pane is a tab folder
 * ("Browser" / "Tracked files" / "Debug") and whose lower pane is the chat input. The input stays visible
 * whichever tab is selected, which is what makes the tracked-files tab useful — double-clicking
 * an entry types a {@code re-read <path>} line into the box you are looking at.
 *
 * <p>Everything site-specific is funnelled through a small set of hooks: the home URL, the
 * WebView2 user-data directory, CSS selectors for the editor / send / stop controls, and the
 * conversation-scraping script. Subclasses supply those and little else.
 *
 * <p><b>Selector strings must not contain single quotes</b> — they are embedded into JavaScript
 * inside {@code '...'} by {@link #querySelectorChain}.
 */
public abstract class WebChatFrame extends ContentFrame implements DS_SingleRowCfg, DebuggableFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper mapper = new ObjectMapper();

    // Max wait for a debug-API script result before giving up (browser/script endpoint).
    private static final int SCRIPT_TIMEOUT_SECONDS = 10;

    // Send-button click: poll until the composer enables the button after insertText.
    // ProseMirror updates its internal state (which gates the button) slightly after the
    // DOM insert, later than any single fixed delay would reliably catch.
    private static final int SEND_MAX_ATTEMPTS = 20;
    private static final int SEND_RETRY_MS = 120;

    // Input backup
    private static final int BACKUP_INTERVAL_MS = 10_000;

    // DOM dump: chars per log line. A whole DOM on one line runs to megabytes, which defeats
    // tailing and grepping the log — the two things the dump exists to support.
    private static final int DOM_LOG_CHUNK = 8_000;

    // ORM-persisted settings. These ride in the frame's persistence suffix (see
    // ContentFrame#getPersistenceSuffix), which BaseApp captures for every pinned frame — that
    // is what makes the tracked-file list survive a restart per frame rather than per class.
    @DS_ORM protected String frameUuid;
    @DS_ORM protected int browserWeight = 80;
    @DS_ORM protected int inputWeight = 20;
    @DS_ORM protected boolean webInputHidden = false;
    // Last URL shown in the browser. Persisted so a pinned frame reopens where
    // it was. Kept live by the WebView2 SourceChanged listener.
    @DS_ORM protected String currentUrl = "";
    // Tracked files, before file sets existed: a flat per-frame list. Kept only so a frame pinned
    // by an older build still loads; migrateLegacyTrackedFiles() empties it into localSet on the
    // first build of the tab, after which it is written out empty.
    @DS_ORM(elementClass = TrackedFileCfg.class)
    protected List<TrackedFileCfg> trackedFiles = new ArrayList<>();
    // This frame's own set: the files that belong to this chat alone, with their own wording.
    // "Make permanent" in the sets dialog copies it into the shared library.
    @DS_ORM protected FileSet localSet = new FileSet("");
    // Permanent sets this frame uses, by id. References rather than copies, so editing a set in
    // the library changes every chat that chose it.
    @DS_ORM(elementClass = FileSetRefCfg.class)
    protected List<FileSetRefCfg> chosenSets = new ArrayList<>();

    private int displayNumber;
    private PanelName defaultPanel = PanelName.CENTER_LEFT;
    private Text urlBar;
    private DS_SashForm sashForm;
    private CTabFolder topFolder;
    private DS_WebView2 webView;
    private WebChatInputArea chatInputArea;
    private Tree trackedTree;
    private Label debugStatusLabel;
    private boolean isActive = false;
    private final List<HistoryDialog.HistoryEntry> history = new ArrayList<>();

    private String lastBackedUpText = "";
    private boolean backupTimerActive = false;

    /**
     * Create a web chat frame.
     * Call setFrameUuid() and setDisplayNumber() before createContent().
     */
    protected WebChatFrame(Subapp owner) {
        super(owner);
    }

    // =========================================================================
    // Site hooks
    // =========================================================================

    /** Page to open when the frame has no remembered URL. */
    protected abstract String getHomeUrl();

    /** Site name for titles, logs and tooltips, e.g. "Claude.ai". */
    protected abstract String getSiteName();

    /** What to call the assistant in the excavated-messages dialog, e.g. "Claude". */
    protected abstract String getAssistantLabel();

    /**
     * Absolute WebView2 user-data directory. Distinct directories give independent logins, so
     * every site needs its own.
     */
    protected abstract Path getUserDataDir();

    /** Folder under {@code data_runtime} for input backups, e.g. "claude_input_backup". */
    protected abstract String getBackupDirName();

    /** Selectors for the site's send button, tried in order. */
    protected abstract String[] getSendButtonSelectors();

    /** Selectors for the site's stop/cancel button, tried in order. */
    protected abstract String[] getStopButtonSelectors();

    /**
     * A self-contained JS expression returning {@code JSON.stringify} of an array of
     * {@code {role, text}} objects, where role is "human" or "assistant". Wholly site-specific:
     * conversation markup has nothing in common between sites.
     */
    protected abstract String getExcavateScript();

    /** Tab icon. */
    protected abstract IconCache.IconDef getTabIconDef();

    /**
     * Selectors for the composer's editable element, tried in order. The default covers any
     * ProseMirror-based composer, which is most of them.
     */
    protected String[] getEditorSelectors() {
        return new String[]{"div.tiptap.ProseMirror", "[contenteditable=\"true\"]"};
    }

    /**
     * Optional selector for an ancestor that wraps the whole composer, used by the show/hide
     * toggle. When null, the toggle falls back to walking up for a sticky element or a form.
     */
    protected String getComposerShortcutSelector() {
        return null;
    }

    // =========================================================================
    // Identity
    // =========================================================================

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
        return getAssistantLabel() + " #" + displayNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return defaultPanel;
    }

    // =========================================================================
    // JS construction
    // =========================================================================

    /**
     * Build {@code document.querySelector('a') || document.querySelector('b') || ...}, evaluating
     * to the first match or null. Selectors are embedded in single quotes, so they must not
     * contain any.
     */
    protected static String querySelectorChain(String[] selectors) {
        if (selectors == null || selectors.length == 0) {
            return "null";
        }
        StringBuilder sb = new StringBuilder();
        for (String selector : selectors) {
            if (sb.length() > 0) {
                sb.append(" || ");
            }
            sb.append("document.querySelector('").append(selector).append("')");
        }
        return sb.toString();
    }

    /**
     * Report whether the send button was clicked, found-but-disabled, or absent, so the retry
     * loop can tell "not ready yet" from "wrong page".
     */
    private String sendClickScript() {
        return "(function() {" +
               "  try {" +
               "    var btn = " + querySelectorChain(getSendButtonSelectors()) + ";" +
               "    if (!btn) return 'notfound';" +
               "    if (btn.disabled) return 'disabled';" +
               "    btn.click();" +
               "    return 'clicked';" +
               "  } catch (e) {" +
               "    return 'error: ' + e;" +
               "  }" +
               "})()";
    }

    private String stopClickScript() {
        return "(function() {" +
               "  var btn = " + querySelectorChain(getStopButtonSelectors()) + ";" +
               "  if (btn) { btn.click(); return 'stopped'; }" +
               "  return 'not found';" +
               "})()";
    }

    /**
     * True while the site is generating. Falls back to scanning every button for an aria-label
     * mentioning "stop", which catches label changes the declared selectors miss.
     */
    private String processingPollScript() {
        return "(function() {" +
               "  var stopBtn = " + querySelectorChain(getStopButtonSelectors()) + ";" +
               "  if (stopBtn) return true;" +
               "  var allBtns = document.querySelectorAll('button');" +
               "  for (var i = 0; i < allBtns.length; i++) {" +
               "    var label = allBtns[i].getAttribute('aria-label') || '';" +
               "    if (label.toLowerCase().includes('stop')) return true;" +
               "  }" +
               "  return false;" +
               "})()";
    }

    /**
     * Defines {@code dsFindComposer()}, which locates the page's native composer container so it
     * can be hidden or shown. Both hide and show use it so they always target the same element.
     */
    private String composerFinderJs() {
        String shortcut = getComposerShortcutSelector();
        return "function dsFindComposer(){" +
               "  var editor = " + querySelectorChain(getEditorSelectors()) + ";" +
               "  if (!editor) return null;" +
               (shortcut == null ? "" :
               "  var direct = editor.closest('" + shortcut + "');" +
               "  if (direct) return direct;") +
               "  var c = editor;" +
               "  for (var i = 0; i < 8; i++) {" +
               "    c = c.parentElement;" +
               "    if (!c) return null;" +
               "    var s = window.getComputedStyle(c);" +
               "    if (s.position === 'sticky' || c.tagName === 'FORM') return c;" +
               "  }" +
               "  return null;" +
               "}";
    }

    // =========================================================================
    // Sending
    // =========================================================================

    private void sendMessage() {
        String message = chatInputArea.getText();
        if (message == null || message.trim().isEmpty()) {
            log.debug("Empty message, not sending");
            return;
        }

        log.info("Sending message ({} chars)", message.length());

        history.add(new HistoryDialog.HistoryEntry(message));

        injectMessage(message, success -> {
            if (isDisposed()) return;
            if (success) {
                chatInputArea.clearAndFocus();
                log.debug("Message sent successfully");
                startProcessingStatePolling();
            } else {
                log.warn("Failed to inject message into {}", getSiteName());
            }
        });
    }

    private void stopResponse() {
        if (webView == null || webView.isDisposed()) {
            return;
        }
        webView.executeScript(stopClickScript(), result -> {
            log.debug("Stop response: {}", result);
            if (!isDisposed()) chatInputArea.setProcessingState(false);
        });
    }

    /**
     * Poll the site to detect processing state (stop button visible).
     * Only polls when frame is visible and active.
     */
    private void startProcessingStatePolling() {
        if (webView == null || webView.isDisposed()) {
            return;
        }
        getDisplay().timerExec(100, this::pollProcessingState);
    }

    private void pollProcessingState() {
        if (isDisposed() || webView == null || webView.isDisposed()
                || chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }

        if (!isVisible() || !isActive) {
            // Frame not active - if we were processing, keep polling but less frequently
            if (chatInputArea.isProcessing()) {
                getDisplay().timerExec(2000, this::pollProcessingState);
            }
            return;
        }

        webView.executeScript(processingPollScript(), result -> {
            if (isDisposed() || chatInputArea == null || chatInputArea.isDisposed()) return;

            boolean isProcessing = "true".equals(result);

            if (isProcessing != chatInputArea.isProcessing()) {
                chatInputArea.setProcessingState(isProcessing);
                log.debug("Processing state changed: {}", isProcessing);
            }

            if (isProcessing) {
                getDisplay().timerExec(500, this::pollProcessingState);
            }
        });
    }

    /**
     * Insert the message into the site's editor and submit.
     * Async - calls onResult with true if text was injected and send was triggered.
     */
    private void injectMessage(String message, Consumer<Boolean> onResult) {
        if (webView == null || webView.isDisposed()) {
            onResult.accept(false);
            return;
        }

        // Escape message for JavaScript string
        String escapedMessage = message
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
            .replace("\r", "\\r");

        // Focus editor and insert text via execCommand. Setting textContent directly does not
        // work: ProseMirror only registers input that arrives through real editing events.
        String insertScript =
            "(function() {" +
            "  var editor = " + querySelectorChain(getEditorSelectors()) + ";" +
            "  if (!editor) {" +
            "    return 'no editor';" +
            "  }" +
            "  editor.focus();" +
            "  var result = document.execCommand('insertText', false, '" + escapedMessage + "');" +
            "  return result ? 'ok' : 'execCommand failed';" +
            "})()";

        webView.executeScript(insertScript, result -> {
            if (isDisposed()) return;
            // WebView2 returns JSON strings with embedded quotes: "\"ok\""
            if ("\"ok\"".equals(result)) {
                // Small delay then click send button
                getDisplay().timerExec(50, this::clickSendButton);
                onResult.accept(true);
            } else {
                log.warn("Failed to insert text: {}", result);
                onResult.accept(false);
            }
        });
    }

    /**
     * Click the site's send button.
     * <p>
     * After {@code injectMessage} inserts text, the editor (ProseMirror) enables the send
     * button only once its own state updates, which can lag the DOM insert. So instead of a
     * single fixed-delay click, poll the button's own disabled flag and click when it clears.
     */
    private void clickSendButton() {
        clickSendButtonAttempt(0);
    }

    private void clickSendButtonAttempt(int attempt) {
        if (webView == null || webView.isDisposed()) {
            return;
        }
        webView.executeScript(sendClickScript(), result -> onSendClickResult(result, attempt));
    }

    private void onSendClickResult(String result, int attempt) {
        if (isDisposed()) {
            return;
        }
        if ("\"clicked\"".equals(result)) {
            log.debug("Send button clicked (attempt {})", attempt + 1);
            return;
        }
        if (attempt + 1 >= SEND_MAX_ATTEMPTS) {
            log.warn("Send button not clickable after {} attempts: {}", attempt + 1, result);
            return;
        }
        // 'disabled' (composer not ready yet) or 'notfound' — retry shortly.
        getDisplay().timerExec(SEND_RETRY_MS, () -> clickSendButtonAttempt(attempt + 1));
    }

    // =========================================================================
    // Dialogs
    // =========================================================================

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

    private void insertBlurb(String text) {
        if (chatInputArea == null || chatInputArea.isDisposed()) {
            return;
        }
        chatInputArea.insertAtCaret(text);
        log.debug("Inserted blurb ({} chars)", text.length());
    }

    /**
     * Excavate messages from the current conversation using the site's scraping script.
     */
    private void excavateMessages() {
        if (webView == null || webView.isDisposed()) {
            log.warn("WebView not available for message excavation");
            return;
        }

        log.info("Excavating messages from conversation");

        webView.executeScript(getExcavateScript(), result -> {
            if (isDisposed() || result == null) {
                if (result == null) log.warn("Extraction script returned null");
                return;
            }

            try {
                // WebView2 returns JSON-encoded string: the JS JSON.stringify result
                // is itself a string, so WebView2 wraps it in quotes. We need to unwrap.
                String jsonResult = unquoteJson(result);
                log.debug("Extraction result: {} chars", jsonResult.length());

                JsonNode root = mapper.readTree(jsonResult);

                if (root.has("error")) {
                    log.warn("Extraction error: {}", root.get("error").asText());
                    return;
                }

                List<ExcavatedMessagesDialog.MessageEntry> messages = new ArrayList<>();
                if (root.isArray()) {
                    for (JsonNode node : root) {
                        String role = node.get("role").asText();
                        String text = node.get("text").asText();
                        messages.add(new ExcavatedMessagesDialog.MessageEntry(role, text));
                    }
                }

                log.info("Excavated {} messages", messages.size());

                ExcavatedMessagesDialog dialog = new ExcavatedMessagesDialog(
                        sashForm.getShell(), messages, getApp(), getAssistantLabel());
                dialog.open();

            } catch (Exception e) {
                log.error("Failed to excavate messages: {}", e.getMessage());
            }
        });
    }

    /**
     * Toggle visibility of the site's own input area inside the page.
     */
    private void toggleWebInputArea() {
        if (webView == null || webView.isDisposed()) {
            log.warn("WebView not available for toggle");
            return;
        }

        webInputHidden = !webInputHidden;

        String script = webInputHidden
            ? getHideWebInputScript()
            : getShowWebInputScript();

        webView.executeScript(script, result -> {
            if (isDisposed()) return;
            if ("\"not found\"".equals(result)) {
                log.warn("Could not find web input area to toggle");
                webInputHidden = !webInputHidden;
                return;
            }
            chatInputArea.setWebInputHidden(webInputHidden);
            log.debug("Web input area {}", webInputHidden ? "hidden" : "shown");
        });
    }

    private String getHideWebInputScript() {
        return "(function() {" +
               composerFinderJs() +
               "  var container = dsFindComposer();" +
               "  if (!container) return 'not found';" +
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
        return "(function() {" +
               composerFinderJs() +
               "  var container = dsFindComposer();" +
               "  if (!container) return 'not found';" +
               "  var orig = JSON.parse(container.dataset.dsOriginalStyles || '{}');" +
               "  container.style.opacity = orig.opacity || '';" +
               "  container.style.position = orig.position || '';" +
               "  container.style.height = orig.height || '';" +
               "  container.style.pointerEvents = orig.pointerEvents || '';" +
               "  return 'shown';" +
               "})()";
    }

    // =========================================================================
    // Content
    // =========================================================================

    @Override
    public void createContent() {
        log.info("Creating {} frame", getSiteName());

        Path userDataPath = getUserDataDir();
        log.info("WebView2 user data directory: {}", userDataPath);

        // Frame layout: URL bar on top, sash (tabs + input) fills the rest
        GridLayout frameLayout = new GridLayout(1, false);
        frameLayout.marginWidth = 0;
        frameLayout.marginHeight = 0;
        frameLayout.verticalSpacing = 2;
        setLayout(frameLayout);

        // Read-only URL bar showing the browser's current address (selectable, copyable)
        urlBar = new Text(this, SWT.READ_ONLY | SWT.SINGLE | SWT.BORDER);
        urlBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        urlBar.setText(currentUrl == null ? "" : currentUrl);

        // Vertical SashForm: tab folder on top, input area on the bottom
        sashForm = new DS_SashForm(this, SWT.VERTICAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // The browser lives in a tab rather than directly in the sash so the tracked-files list
        // has somewhere to go. CTabFolder switches tabs with setVisible, never by reparenting,
        // so the WebView2's HWND — bound once at construction — stays valid.
        topFolder = new CTabFolder(sashForm, SWT.BORDER);

        CTabItem browserTab = new CTabItem(topFolder, SWT.NONE);
        browserTab.setText("Browser");
        webView = new DS_WebView2(topFolder, SWT.NONE, null, userDataPath);
        browserTab.setControl(webView);

        CTabItem trackedTab = new CTabItem(topFolder, SWT.NONE);
        trackedTab.setText("Tracked files");
        trackedTab.setControl(createTrackedFilesPanel(topFolder));

        CTabItem debugTab = new CTabItem(topFolder, SWT.NONE);
        debugTab.setText("Debug");
        debugTab.setControl(createDebugPanel(topFolder));

        topFolder.setSelection(browserTab);

        // Track the live URL: full navigations and single-page route changes
        webView.setSourceChangedListener(this::onSourceChanged);

        // Navigate when WebView2 is initialized: restored URL if present, else the site home
        webView.onReady(() -> {
            if (isDisposed() || webView.isDisposed()) return;
            String target = (currentUrl != null && !currentUrl.isBlank()) ? currentUrl : getHomeUrl();
            navigateAndTrack(target);
            log.info("WebView2 ready, navigating to {}", target);
        });

        // Input area (text input + buttons)
        chatInputArea = new WebChatInputArea(sashForm, SWT.NONE, getApp());
        chatInputArea.setSiteName(getSiteName());
        chatInputArea.setSendListener(this::sendMessage);
        chatInputArea.setStopListener(this::stopResponse);
        chatInputArea.setHistoryButtonListener(e -> showHistory());
        chatInputArea.setBlurbButtonListener(e -> showBlurbs());
        chatInputArea.setExcavateButtonListener(e -> excavateMessages());
        chatInputArea.setToggleListener(this::toggleWebInputArea);

        // Apply send key mode from subapp settings
        chatInputArea.setSendKeyMode(((WebChatSubapp) getOwnerSubapp()).getSendKeyMode());

        // Register as snippet target when input gains focus
        chatInputArea.getInputText().addListener(SWT.FocusIn, e -> {
            SnippetsFrame.registerSnippetTarget(this);
        });

        // Load tab icon and apply to tab
        Image icon = getApp().getIconCache().get(getTabIconDef());
        if (icon != null) {
            setTabIcon(icon);
        }

        // Set weights from settings
        sashForm.setWeights(new int[]{browserWeight, inputWeight});

        // Input backup: start timer on focus, stop on focus lost
        chatInputArea.getInputText().addListener(SWT.FocusIn, e -> startBackupTimer());
        chatInputArea.getInputText().addListener(SWT.FocusOut, e -> stopBackupTimer());
    }

    // =========================================================================
    // Tracked Files
    // =========================================================================

    /**
     * The tracked-files tab: a tree of file sets plus Add / Remove / Re-read selected / Sets.
     * Double-click or "Re-read selected" writes one instruction line per file into the input box
     * below, worded by the set the file arrived in.
     *
     * <p>The top level is one node per set — this frame's local set first, then every permanent
     * set the frame has chosen — and the files hang beneath their set. Grouping by set is what
     * lets the same path be worded one way here and another way elsewhere.
     */
    private Composite createTrackedFilesPanel(Composite parent) {
        migrateLegacyTrackedFiles();

        Composite trackedPanel = new Composite(parent, SWT.NONE);
        GridLayout trackedLayout = new GridLayout(2, false);
        trackedLayout.marginWidth = 8;
        trackedLayout.marginHeight = 8;
        trackedPanel.setLayout(trackedLayout);

        trackedTree = new Tree(trackedPanel, SWT.BORDER | SWT.V_SCROLL | SWT.MULTI);
        trackedTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        trackedTree.addListener(SWT.DefaultSelection, e -> insertReReadForSelection());

        Composite trackedButtons = new Composite(trackedPanel, SWT.NONE);
        trackedButtons.setLayout(new GridLayout(1, true));
        trackedButtons.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        Button addButton = new Button(trackedButtons, SWT.PUSH);
        addButton.setText("Add...");
        addButton.setToolTipText("Add files to this chat's local set");
        addButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        addButton.addListener(SWT.Selection, e -> addTrackedFiles());

        Button removeButton = new Button(trackedButtons, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.setToolTipText("Remove local files, or stop using a permanent set");
        removeButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        removeButton.addListener(SWT.Selection, e -> removeSelectedTracked());

        Button reReadButton = new Button(trackedButtons, SWT.PUSH);
        reReadButton.setText("Re-read selected");
        reReadButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        reReadButton.addListener(SWT.Selection, e -> insertReReadForSelection());

        Button setsButton = new Button(trackedButtons, SWT.PUSH);
        setsButton.setText("Sets...");
        setsButton.setToolTipText("Choose which permanent sets this chat uses, and edit their wording");
        setsButton.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        setsButton.addListener(SWT.Selection, e -> openFileSetsDialog());

        refreshTrackedTree();
        return trackedPanel;
    }

    /**
     * Move a pre-file-set tracked list into the local set. Frames pinned by an older build carry
     * their files in {@code trackedFiles}; emptying it here means the next save writes only the
     * new shape, and the old field stays present purely so that load still works.
     */
    private void migrateLegacyTrackedFiles() {
        if (trackedFiles.isEmpty()) {
            return;
        }
        int moved = 0;
        for (TrackedFileCfg tracked : trackedFiles) {
            if (localSet.addPath(tracked.getPath())) {
                moved++;
            }
        }
        trackedFiles.clear();
        log.info("Migrated {} tracked files into the local file set of {} #{}",
                moved, getSiteName(), displayNumber);
    }

    /** Add files to this frame's local set. Permanent sets are edited in the sets dialog. */
    private void addTrackedFiles() {
        FileDialog fd = new FileDialog(getShell(), SWT.OPEN | SWT.MULTI);
        fd.setText("Add files to the local set");
        if (fd.open() == null) return;
        String filterPath = fd.getFilterPath();
        for (String name : fd.getFileNames()) {
            localSet.addPath(Path.of(filterPath, name).toString());
        }
        refreshTrackedTree();
    }

    /**
     * Remove whatever the selection means: a permanent set node stops being used by this frame,
     * a local file leaves the local set.
     *
     * <p>Files inside a permanent set are left alone. Deleting one from here would silently
     * change every other frame using that set, so that belongs in the sets dialog where the
     * consequence is visible.
     */
    private void removeSelectedTracked() {
        TreeItem[] selection = trackedTree.getSelection();
        if (selection.length == 0) return;

        int skipped = 0;
        for (TreeItem item : selection) {
            TreeItem parentItem = item.getParentItem();
            if (parentItem == null) {
                FileSet set = (FileSet) item.getData();
                if (set == localSet) {
                    skipped++;  // the local set is the frame's own; there is nothing to detach
                    continue;
                }
                chosenSets.removeIf(ref -> ref.getSetId().equals(set.getId()));
            } else {
                FileSet owner = (FileSet) parentItem.getData();
                if (owner != localSet) {
                    skipped++;
                    continue;
                }
                localSet.removePath((String) item.getData());
            }
        }

        refreshTrackedTree();
        if (skipped > 0) {
            log.debug("Remove ignored {} selected rows: the local set node, or files of a permanent set",
                    skipped);
        }
    }

    /**
     * Rebuild the tree: the local set first, then the chosen permanent sets.
     *
     * <p>Unlike the flat list this replaces, nothing here depends on widget and model staying in
     * the same order — every node carries the object it stands for.
     */
    private void refreshTrackedTree() {
        if (trackedTree == null || trackedTree.isDisposed()) return;
        trackedTree.removeAll();
        addSetNode(localSet, localSetLabel());
        for (FileSet set : resolveChosenSets()) {
            addSetNode(set, set.getDisplayName());
        }
    }

    private void addSetNode(FileSet set, String label) {
        set.sortFiles();
        TreeItem setItem = new TreeItem(trackedTree, SWT.NONE);
        setItem.setText(label + "  (" + set.getFiles().size() + ")");
        setItem.setData(set);
        for (TrackedFileCfg file : set.getFiles()) {
            TreeItem fileItem = new TreeItem(setItem, SWT.NONE);
            fileItem.setText(file.getPath());
            fileItem.setData(file.getPath());
        }
        setItem.setExpanded(true);
    }

    private String localSetLabel() {
        String name = localSet.getName().trim();
        return name.isEmpty() ? "Local files" : "Local files: " + name;
    }

    /**
     * The permanent sets this frame has chosen, read from the library each time rather than
     * cached. Reading is what makes an edit in another frame's dialog show up here, and what
     * makes a set deleted from the library simply stop appearing instead of lingering as a
     * stale copy. Ids that no longer resolve are skipped.
     */
    private List<FileSet> resolveChosenSets() {
        List<FileSet> resolved = new ArrayList<>();
        if (chosenSets.isEmpty()) return resolved;

        List<FileSet> library = new FileSetStore(getApp()).load();
        for (FileSetRefCfg ref : chosenSets) {
            for (FileSet set : library) {
                if (set.getId().equals(ref.getSetId())) {
                    resolved.add(set);
                    break;
                }
            }
        }
        return resolved;
    }

    /**
     * Insert a re-read line for every selected file. A selected set node stands for all of its
     * files. Shared by double-click and the button.
     */
    private void insertReReadForSelection() {
        for (TreeItem item : trackedTree.getSelection()) {
            TreeItem parentItem = item.getParentItem();
            if (parentItem == null) {
                FileSet set = (FileSet) item.getData();
                for (TrackedFileCfg file : set.getFiles()) {
                    insertReReadLine(set.renderReReadLine(file.getPath()));
                }
            } else {
                FileSet owner = (FileSet) parentItem.getData();
                insertReReadLine(owner.renderReReadLine((String) item.getData()));
            }
        }
    }

    /**
     * Insert one instruction line into the input box as its own line: if the caret sits mid-line,
     * break first so the directive never fuses with already-typed text.
     */
    private void insertReReadLine(String line) {
        if (chatInputArea == null || chatInputArea.isDisposed()) return;
        Text text = chatInputArea.getInputText();
        int caret = text.getCaretPosition();
        boolean atLineStart = caret == 0 || text.getText().charAt(caret - 1) == '\n';
        chatInputArea.insertAtCaret((atLineStart ? "" : "\n") + line + "\n");
    }

    /**
     * Open the sets dialog and take its result. The dialog edits copies, so a cancelled dialog
     * leaves both the local set and the chosen references exactly as they were.
     */
    private void openFileSetsDialog() {
        List<String> chosenIds = new ArrayList<>();
        for (FileSetRefCfg ref : chosenSets) {
            chosenIds.add(ref.getSetId());
        }

        FileSetsDialog dialog = new FileSetsDialog(getShell(), getApp(), localSet, chosenIds);
        if (!dialog.open()) return;

        localSet.copyContentFrom(dialog.getLocalSet());
        chosenSets.clear();
        for (String id : dialog.getChosenIds()) {
            chosenSets.add(new FileSetRefCfg(id));
        }

        refreshTrackedTree();
        log.debug("File sets applied to {} #{}: {} local files, {} chosen sets",
                getSiteName(), displayNumber, localSet.getFiles().size(), chosenSets.size());
    }

    // =========================================================================
    // Debug
    // =========================================================================

    /**
     * The debug tab. When sending or excavating stops working the cause is almost always that the
     * site changed its markup out from under the selectors returned by {@link #getSendButtonSelectors()}
     * and friends. Only the live DOM can settle that: these pages build themselves in JavaScript,
     * so the browser's own view-source shows an empty shell and tells you nothing.
     */
    private Composite createDebugPanel(Composite parent) {
        Composite debugPanel = new Composite(parent, SWT.NONE);
        GridLayout debugLayout = new GridLayout(1, false);
        debugLayout.marginWidth = 8;
        debugLayout.marginHeight = 8;
        debugPanel.setLayout(debugLayout);

        Button dumpDomButton = new Button(debugPanel, SWT.PUSH);
        dumpDomButton.setText("Log rendered DOM");
        dumpDomButton.setToolTipText("Write the live DOM of the current page to the log at INFO level");
        dumpDomButton.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        dumpDomButton.addListener(SWT.Selection, e -> logRenderedDom());

        debugStatusLabel = new Label(debugPanel, SWT.WRAP);
        debugStatusLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        debugStatusLabel.setText("");

        return debugPanel;
    }

    /**
     * Dump {@code documentElement.outerHTML} to the log at INFO.
     *
     * <p>Deliberately uses the asynchronous WebView2 call rather than {@link #executeScript(String)}:
     * this runs on the UI thread, and the blocking variant waits for a completion that only the UI
     * thread can deliver — it refuses the call rather than deadlock.
     */
    private void logRenderedDom() {
        if (webView == null || webView.isDisposed()) {
            log.warn("WebView not available, cannot dump DOM");
            setDebugStatus("WebView not available.");
            return;
        }

        setDebugStatus("Reading DOM...");
        webView.executeScript("document.documentElement.outerHTML", result -> {
            if (isDisposed()) return;
            if (result == null) {
                log.warn("DOM dump returned null");
                setDebugStatus("DOM dump returned null.");
                return;
            }
            try {
                // Decoded with Jackson rather than unquoteJson(): a whole DOM is dense with
                // non-ASCII, which arrives as backslash-u escapes that the hand-rolled unquoter
                // leaves untouched.
                String html = mapper.readTree(result).asText();
                logDomChunks(html);
                setDebugStatus("Logged " + html.length() + " chars at INFO.");
            } catch (Exception e) {
                log.error("Failed to decode DOM dump: {}", e.getMessage());
                setDebugStatus("Failed to decode DOM: " + e.getMessage());
            }
        });
    }

    /**
     * Write the DOM to the log in fixed-size pieces, fenced by banners. The pieces carry
     * {@code [dom i/n]} markers so a dump can be told apart from ordinary logging and stitched
     * back together; the split is by character count, not by any structure in the markup.
     */
    private void logDomChunks(String html) {
        int chunks = (html.length() + DOM_LOG_CHUNK - 1) / DOM_LOG_CHUNK;
        log.info("===== DOM BEGIN [{}] url={} chars={} chunks={} =====",
                getSiteName(), currentUrl, html.length(), chunks);
        for (int i = 0; i < chunks; i++) {
            int from = i * DOM_LOG_CHUNK;
            int to = Math.min(from + DOM_LOG_CHUNK, html.length());
            log.info("[dom {}/{}] {}", i + 1, chunks, html.substring(from, to));
        }
        log.info("===== DOM END [{}] =====", getSiteName());
    }

    private void setDebugStatus(String message) {
        if (debugStatusLabel != null && !debugStatusLabel.isDisposed()) {
            debugStatusLabel.setText(message);
            debugStatusLabel.getParent().layout();
        }
    }

    // =========================================================================
    // Persistence / lifecycle
    // =========================================================================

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
    public ObjectNode getPersistenceSuffix() {
        // Capture the live URL into the persisted field before serialization,
        // so a pinned frame reopens at the last shown page.
        if (webView != null && !webView.isDisposed()) {
            String liveUrl = webView.getSource();
            if (liveUrl != null && !liveUrl.isBlank()) {
                currentUrl = liveUrl;
            }
        }
        return super.getPersistenceSuffix();
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible()) {
            log.trace("{} frame activated", getSiteName());
            isActive = true;

            // Make this the target for /api/browser/script DOM inspection while it is the visible frame.
            DebugApiServer.setDebuggableFrameSupplier(() -> this);

            // Check if WebView lost its content (happens when control is reparented)
            if (webView == null || webView.isDisposed()) {
                log.trace("WebView is null or disposed");
                return;
            }

            log.trace("Last known URL: '{}'", currentUrl);

            if (currentUrl.isEmpty() || "about:blank".equals(currentUrl)) {
                log.info("WebView content lost, re-navigating to {}", getHomeUrl());
                navigateAndTrack(getHomeUrl());
            }
        } else if (t.becameHidden()) {
            log.debug("{} frame deactivated", getSiteName());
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

    /**
     * Set the send key mode. Called by the owning subapp when the setting changes.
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

    // =========================================================================
    // WebView2 Helpers
    // =========================================================================

    /**
     * Navigate to URL and update the tracked currentUrl field.
     * DS_WebView2 has no getUrl(), so we track the last navigated URL manually.
     */
    private void navigateAndTrack(String url) {
        currentUrl = url;
        updateUrlBar();
        webView.navigate(url, () -> log.info("Page loaded: {}", url));
    }

    /**
     * Navigate this frame to {@code url}. If the WebView2 is not yet initialized, the URL is
     * remembered as {@link #currentUrl} and the onReady handler navigates to it once ready.
     */
    public void navigateTo(String url) {
        if (webView == null || webView.isDisposed()) {
            currentUrl = url;
            updateUrlBar();
            return;
        }
        navigateAndTrack(url);
    }

    /** The last URL this frame navigated to (or was tracked at), or null. */
    public String getCurrentUrl() {
        return currentUrl;
    }

    /**
     * Called by the WebView2 SourceChanged listener whenever the URL changes,
     * including same-page (single-page) navigation within the site.
     */
    private void onSourceChanged(String url) {
        if (isDisposed() || url == null) {
            return;
        }
        currentUrl = url;
        updateUrlBar();
        log.trace("Source changed: {}", url);
    }

    private void updateUrlBar() {
        if (urlBar != null && !urlBar.isDisposed()) {
            urlBar.setText(currentUrl == null ? "" : currentUrl);
        }
    }

    /**
     * Unquote a JSON-encoded string result from WebView2's executeScript.
     * WebView2 returns JS string values as JSON strings with embedded quotes,
     * e.g. a JS string "hello" comes back as the Java string "\"hello\"".
     */
    protected static String unquoteJson(String jsonString) {
        if (jsonString == null) return null;
        if (jsonString.startsWith("\"") && jsonString.endsWith("\"") && jsonString.length() >= 2) {
            String inner = jsonString.substring(1, jsonString.length() - 1);
            return inner.replace("\\\"", "\"")
                        .replace("\\\\", "\\")
                        .replace("\\n", "\n")
                        .replace("\\r", "\r")
                        .replace("\\t", "\t");
        }
        return jsonString;
    }

    // =========================================================================
    // DebuggableFrame (debug API: POST /api/browser/script)
    // =========================================================================

    /**
     * Execute JavaScript in the embedded WebView and return its result.
     * <p>
     * MUST be called off the SWT UI thread (the debug API's HTTP worker thread).
     * The WebView2 script call is asynchronous and its completion is delivered on
     * the UI thread; this method launches the call via {@code asyncExec} and blocks
     * the calling thread on the result. Calling it on the UI thread would block the
     * very thread that must deliver the completion, deadlocking.
     *
     * @return the WebView2 result as a JSON-encoded string, or an error marker string
     */
    @Override
    public Object executeScript(String script) {
        if (webView == null || webView.isDisposed()) {
            return "\"WebView not available\"";
        }
        if (getDisplay() == Display.getCurrent()) {
            log.error("executeScript called on the UI thread; refusing (would deadlock)");
            return "\"executeScript must be called off the UI thread\"";
        }

        CompletableFuture<String> future = new CompletableFuture<>();
        getDisplay().asyncExec(() -> runScriptOnUiThread(script, future));
        try {
            return future.get(SCRIPT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            log.warn("executeScript timed out after {}s", SCRIPT_TIMEOUT_SECONDS);
            return "\"script timed out\"";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "\"interrupted\"";
        } catch (ExecutionException e) {
            log.error("executeScript failed: {}", e.getMessage());
            return "\"error\"";
        }
    }

    /** Runs on the UI thread: issue the async WebView2 call, completing the future when it returns. */
    private void runScriptOnUiThread(String script, CompletableFuture<String> future) {
        if (isDisposed() || webView == null || webView.isDisposed()) {
            future.complete("\"WebView not available\"");
            return;
        }
        webView.executeScript(script, future::complete);
    }

    @Override
    public String getDomTree() {
        String script =
            "(function(){" +
            "  function tree(el, depth){" +
            "    if(!el || depth > 4) return null;" +
            "    var o = { tag: el.tagName };" +
            "    if(el.id) o.id = el.id;" +
            "    if(el.className) o.cls = String(el.className).substring(0,60);" +
            "    if(el.getAttribute){ var a = el.getAttribute('aria-label'); if(a) o.aria = a; }" +
            "    if(el.contentEditable === 'true') o.editable = true;" +
            "    if(el.children && el.children.length && depth < 4){" +
            "      o.children = [];" +
            "      for(var i=0;i<Math.min(el.children.length,15);i++){" +
            "        var c = tree(el.children[i], depth+1); if(c) o.children.push(c);" +
            "      }" +
            "    }" +
            "    return o;" +
            "  }" +
            "  return JSON.stringify(tree(document.body, 0));" +
            "})()";
        Object result = executeScript(script);
        return result == null ? "null" : result.toString();
    }

    @Override
    public int highlightElement(String selector) {
        String escaped = selector.replace("\\", "\\\\").replace("'", "\\'");
        String script =
            "(function(){" +
            "  document.querySelectorAll('.ds-debug-highlight').forEach(function(el){" +
            "    el.style.outline = el.dataset.dsOutline || '';" +
            "    el.classList.remove('ds-debug-highlight');" +
            "  });" +
            "  var els = document.querySelectorAll('" + escaped + "');" +
            "  els.forEach(function(el){" +
            "    el.dataset.dsOutline = el.style.outline;" +
            "    el.style.outline = '3px solid red';" +
            "    el.classList.add('ds-debug-highlight');" +
            "  });" +
            "  return els.length;" +
            "})()";
        Object result = executeScript(script);
        if (result == null) {
            return 0;
        }
        String digits = result.toString().replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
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
            Path backupDir = getApp().getWorkingDirectory()
                    .resolve("data_runtime").resolve(getBackupDirName());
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
