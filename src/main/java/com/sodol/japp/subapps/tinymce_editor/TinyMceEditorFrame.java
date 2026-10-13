package com.sodol.japp.subapps.tinymce_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.sodol.japp.core.*;
import com.sodol.japp.elog.Analysis;
import com.sodol.japp.subapps.elog_editor.ElogEditorSubapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetsFrame;
import com.sodol.japp.ui.FileChangeWatcher;
import com.sodol.japp.ui.FileStatusHeader;
import com.sodol.japp.ui.dialogs.UnsavedChangesDialog;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import com.sodol.japp.webview2.DS_WinSpellChecker;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class TinyMceEditorFrame extends ContentFrame implements DS_SingleRowCfg, EditableFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper mapper = new ObjectMapper();

    private static final String VIRTUAL_BASE = "https://virtual.local/tinymce/";

    private static final Map<String, String> MIME_TYPES = Map.ofEntries(
            Map.entry(".html", "text/html"),
            Map.entry(".htm", "text/html"),
            Map.entry(".js", "application/javascript"),
            Map.entry(".css", "text/css"),
            Map.entry(".svg", "image/svg+xml"),
            Map.entry(".png", "image/png"),
            Map.entry(".gif", "image/gif"),
            Map.entry(".jpg", "image/jpeg"),
            Map.entry(".jpeg", "image/jpeg"),
            Map.entry(".woff", "font/woff"),
            Map.entry(".woff2", "font/woff2"),
            Map.entry(".ttf", "font/ttf"),
            Map.entry(".json", "application/json"),
            Map.entry(".ts", "text/plain")
    );

    private static int untitledCounter = 0;

    private static final int BACKUP_INTERVAL_MS = 30_000;

    private final TinyMceEditorSubapp subapp;
    private SectionedBar3 toolbar;
    private SashForm sashForm;
    private DS_WebView2 webView;
    private StyledText sourceText;
    private Composite sourcePane;
    private Composite findBar;
    private Text findText;
    private Label findStatus;
    private boolean findBarVisible;

    // Editor find/replace bar (above the webview). Drives the searchreplace
    // plugin engine through the bridge; replaces the plugin's own dialog.
    private Composite editorPane;
    private Composite editorFindBar;
    private Text editorFindText;
    private Text editorReplaceText;
    private Button editorMatchCaseCheck;
    private Button editorReplaceBtn;
    private Button editorReplaceAllBtn;
    private Label editorFindStatus;
    private boolean editorFindBarVisible;
    private String editorLastFindTerm;   // active search session term, null when none
    private boolean editorLastMatchCase;
    private boolean sourceVisible;
    private boolean dirty;
    private boolean editorReady;
    private long constructTime;
    private long webViewReadyTime;

    private final Runnable backupTick = this::onBackupTick;
    private boolean backupTimerScheduled;
    private String lastBackupContent;

    @DS_ORM private int sashWeightEditor = 60;
    @DS_ORM private int sashWeightSource = 40;

    @DS_ORM private Path filePath;
    @DS_ORM private int untitledNumber;

    /** Who may edit this document: read-only (nobody), user (this editor), or MCP (Claude). */
    public enum EditMode { READ_ONLY, USER, MCP }
    @DS_ORM private EditMode editMode = EditMode.USER;
    private Path protectedPath; // path currently registered in GlobalsSharedBetweenSubapps' protected set, or null
    private Button roRadio, userRadio, mcpRadio;
    private FileChangeWatcher fileWatcher; // auto-reload on disk change, in MCP/read-only modes
    private FileStatusHeader statusHeader;  // file timestamp + reload indicator
    @DS_ORM private String notifyTargetId;  // chosen HeadlessRider session to notify
    private String lastNotifiedContent;     // file content at the last "updated" notification (change detection)
    @DS_ORM private boolean notifyOnMcpSwitch = true;  // send "file updated" when switching to MCP mode
    private Button notifyCheck;                        // toolbar checkbox

    @DS_ORM private int scrollTop;          // editor content scroll position (persisted for pinned frames)
    private int pendingScrollTop = -1;      // scroll offset to apply once content loads (restore)

    @DS_ORM private boolean spellcheckEnabled = true;   // browser spellcheck (red squiggles), persisted
    private Button spellcheckCheck;                      // toolbar checkbox

    // Spelling suggestions for the TinyMCE context menu (Chromium never exposes its
    // own): the page asks the tmcSpell host object, answered by the Windows spell
    // checker. Created lazily on first lookup; a failure disables lookups for good.
    private DS_HostObject spellHost;
    private DS_WinSpellChecker winSpell;
    private boolean winSpellFailed;

    public TinyMceEditorFrame(TinyMceEditorSubapp subapp, Path filePath) {
        super(subapp);
        this.constructTime = System.currentTimeMillis();
        this.subapp = subapp;
        this.filePath = filePath;
        if (filePath == null) {
            this.untitledNumber = ++untitledCounter;
        }
    }

    public Path getFilePath() {
        return filePath;
    }

    public void updateTOC(TinyMceTocFrame toc) {
        if (toc == null) return;
        if (!editorReady) {
            toc.showEmpty("Editor not ready.");
            return;
        }
        String script = """
            (function() {
                if (typeof tinymce === 'undefined' || !tinymce.activeEditor) return '[]';
                var body = tinymce.activeEditor.getBody();
                var hs = body.querySelectorAll('h2,h3,h4,h5,h6');
                var out = [];
                for (var i = 0; i < hs.length; i++) {
                    out.push({
                        index: i,
                        level: parseInt(hs[i].tagName.substring(1)),
                        text: hs[i].innerText || hs[i].textContent || ''
                    });
                }
                return JSON.stringify(out);
            })()
            """;
        webView.executeScript(script, result -> {
            if (result == null) return;
            getDisplay().asyncExec(() -> {
                if (isDisposed()) return;
                try {
                    String headingsJson = mapper.readValue(result, String.class);
                    JsonNode arr = mapper.readTree(headingsJson);
                    java.util.List<TocEntry> entries = new java.util.ArrayList<>();
                    for (JsonNode h : arr) {
                        entries.add(new TocEntry(
                                h.get("index").asInt(),
                                h.get("level").asInt(),
                                h.get("text").asText()));
                    }
                    String sourceName = filePath != null
                            ? filePath.getFileName().toString()
                            : "Untitled-" + untitledNumber;
                    toc.setEntries(sourceName, entries);
                } catch (Exception e) {
                    log.error("updateTOC: failed to parse headings", e);
                }
            });
        });
    }

    public void scrollToHeading(int index) {
        if (!editorReady || index < 0) return;
        String script = "(function(){var hs=tinymce.activeEditor.getBody().querySelectorAll('h2,h3,h4,h5,h6');"
                + "var i=" + index + ";if(i<hs.length){hs[i].scrollIntoView({block:'center'});}})()";
        webView.executeScript(script, null);
    }

    @Override
    public boolean acceptsSnippets() {
        return true;
    }

    @Override
    public void insertSnippet(String text) {
        if (!editorReady || text == null) return;
        String escaped = escapeForJs(text);
        webView.executeScript("insertSnippet('" + escaped + "')", result -> {
            getDisplay().asyncExec(() -> {
                if (isDisposed()) return;
                getApp().activate(this);
                webView.setFocusInBrowser();
            });
        });
    }

    /** TMC Tools: scrub Word-paste artifacts from the live document (bridge cleanWordJunk). */
    public void cleanWordArtifacts() {
        if (!editorReady) return;
        webView.executeScript("cleanWordJunk()", result ->
                log.info("cleanWordJunk: removed {} artifact(s) in {}", result, getTitle()));
    }

    @Override
    public String getTitle() {
        String name = filePath != null ? filePath.getFileName().toString() : "Untitled-" + untitledNumber;
        return dirty ? "*" + name : name;
    }

    /**
     * The tab shows the bare file name, which says nothing about which of several same-named
     * files this is. Hang the absolute path off the tab as a tooltip.
     *
     * <p>Hooked here rather than at the five call sites because this is the one place the tab is
     * refreshed from: ContentFrame.setTabItem() also calls it, so a frame dragged to another panel
     * gets a fresh CTabItem with the tooltip already on it.
     */
    @Override
    protected void updateTabText() {
        super.updateTabText();
        if (tabItem != null) {
            // null for an unsaved document, which restores CTabItem's own fallback: show the full
            // label when the tab is too narrow to render it.
            tabItem.setToolTipText(filePath != null ? filePath.toAbsolutePath().toString() : null);
        }
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        createToolbar();

        // Status bar: file timestamp + reload indicator (flashes when the watcher reloads).
        statusHeader = new FileStatusHeader(this);
        statusHeader.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        createMainContent();

        // Auto-reload the document when it changes on disk (e.g. MCP edits it) — gated to
        // MCP/read-only modes so user edits are never clobbered. Mirrors FileViewerFrame.
        fileWatcher = new FileChangeWatcher(getDisplay(), this::onFileChangedExternally);
        ElogEditorSubapp elogAtBuild = getApp().getSubapp(ElogEditorSubapp.class);
        if (elogAtBuild != null) elogAtBuild.addContextListener(elogContextListener);
        addDisposeListener(e -> {
            if (fileWatcher != null) fileWatcher.dispose();
            if (winSpell != null) winSpell.dispose();
            if (elogAtBuild != null) elogAtBuild.removeContextListener(elogContextListener);
            releaseProtection();
        });

        applyEditMode();  // protect the file + set up auto-reload per the (possibly restored) mode
    }

    private void createToolbar() {
        toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());

        // Left: source toggle + ID gen + auto-number
        toolbar.getSectionLeft().addButton("Source", "Toggle HTML source view", this::toggleSourceView);
        toolbar.getSectionLeft().addButton("ID Gen", "Assign data-id to elements without one", this::assignDataIds);
        toolbar.getSectionLeft().addButton("Auto #", "Generate/update heading auto-numbers (H2+)", this::autoNumberHeadings);

        // Spellcheck toggle: a raw SWT checkbox in the left section (font applied by requestLayout).
        spellcheckCheck = new Button(toolbar.getSectionLeft().getComposite(), SWT.CHECK);
        spellcheckCheck.setText("Spellcheck");
        spellcheckCheck.setToolTipText("Toggle browser spellchecking (red squiggles) for this document");
        spellcheckCheck.setSelection(spellcheckEnabled);
        spellcheckCheck.addListener(SWT.Selection, e -> setSpellcheckEnabled(spellcheckCheck.getSelection()));

        // Center: refresh source
        toolbar.getSectionCenter().addButton("Refresh Source \u2192", "Pull editor content into source view", this::refreshSource);

        // Right: Save As... \u2014 safety backup while the app is in development; menu items
        // are sometimes updated incorrectly during work, this button is a reliable fallback.
        toolbar.getSectionRight().addButton("Save As...", "Save document under a new name (backup for File menu)", this::saveAs);

        // Notify a HeadlessRider session that this document changed (decoupled via SessionNotifier).
        toolbar.getSectionRight().addButton("Notify...", "Choose a HeadlessRider session to notify", this::chooseNotifyTarget);
        toolbar.getSectionRight().addButton("Send Update", "Tell the chosen session this file was updated", this::maybeSendUpdate);

        createEditModeSelector();

        // All sections exist now, so the fixed-column GridLayout can give way to the wrapping one.
        toolbar.enableWrapping();

        toolbar.requestLayout();
    }

    /**
     * Edit-mode radio group: read-only / user / MCP. Drives the {@link GlobalsSharedBetweenSubapps} protected-file
     * set (the MCP write_file/edit tools reject protected files) and the editor's own editability.
     */
    private void createEditModeSelector() {
        var section = toolbar.addRightSection();
        section.addLabel("Edit:");
        Composite modeComp = new Composite(section.getComposite(), SWT.NONE);
        RowLayout rl = new RowLayout(SWT.HORIZONTAL);
        rl.center = true; rl.marginTop = 0; rl.marginBottom = 0;
        modeComp.setLayout(rl);

        roRadio = new Button(modeComp, SWT.RADIO);
        roRadio.setText("R/O");
        roRadio.setToolTipText("View only; MCP cannot edit this file");
        userRadio = new Button(modeComp, SWT.RADIO);
        userRadio.setText("User");
        userRadio.setToolTipText("You edit here; MCP cannot edit this file");
        mcpRadio = new Button(modeComp, SWT.RADIO);
        mcpRadio.setText("MCP");
        mcpRadio.setToolTipText("MCP (Claude) may edit; this editor is read-only");

        // Sits with the MCP radio: gates only the automatic notification on switch to MCP mode.
        // The "Send Update" button stays unconditional.
        notifyCheck = new Button(modeComp, SWT.CHECK);
        notifyCheck.setText("Notify");
        notifyCheck.setToolTipText("Send a 'file updated' notification when switching to MCP mode");
        notifyCheck.setSelection(notifyOnMcpSwitch);
        notifyCheck.addListener(SWT.Selection, e -> setNotifyOnMcpSwitch(notifyCheck.getSelection()));

        roRadio.addListener(SWT.Selection, e -> { if (roRadio.getSelection()) setEditMode(EditMode.READ_ONLY); });
        userRadio.addListener(SWT.Selection, e -> { if (userRadio.getSelection()) setEditMode(EditMode.USER); });
        mcpRadio.addListener(SWT.Selection, e -> { if (mcpRadio.getSelection()) setEditMode(EditMode.MCP); });

        syncModeRadios();
    }

    public EditMode getEditMode() { return editMode; }

    private void setEditMode(EditMode mode) {
        editMode = mode;
        saveCfg();
        applyEditMode();
        // Handing the file to MCP: tell the CC session it changed (auto-target, only-if-changed, silent).
        if (mode == EditMode.MCP && notifyOnMcpSwitch) {
            maybeSendUpdate();
        }
    }

    /** Sync the {@link GlobalsSharedBetweenSubapps} protected-file set and the editor's editability to the current mode. */
    private void applyEditMode() {
        // Drop a stale registration first (file changed via Save As, or now MCP-owned).
        if (protectedPath != null && (!protectedPath.equals(filePath) || editMode == EditMode.MCP)) {
            GlobalsSharedBetweenSubapps.unprotectFile(protectedPath);
            protectedPath = null;
        }
        // Protect in read-only and user modes; release in MCP mode.
        if (editMode != EditMode.MCP && filePath != null) {
            GlobalsSharedBetweenSubapps.protectFile(filePath);
            protectedPath = filePath;
        }
        // Only "user" mode is user-editable.
        applyEditorEditable(editMode == EditMode.USER);
        updateWatcher();
        updateSaveState();  // Save belongs to user mode only
    }

    private void applyEditorEditable(boolean editable) {
        if (!editorReady || webView == null || webView.isDisposed()) return;
        String mode = editable ? "design" : "readonly";
        webView.executeScript(
                "(function(){try{tinymce.activeEditor.mode.set('" + mode + "');}"
                + "catch(e){try{tinymce.activeEditor.setMode('" + mode + "');}catch(e2){}}})()", null);
    }

    private void setNotifyOnMcpSwitch(boolean enabled) {
        notifyOnMcpSwitch = enabled;
        saveCfg();
    }

    private void setSpellcheckEnabled(boolean enabled) {
        spellcheckEnabled = enabled;
        saveCfg();
        applySpellcheck();
    }

    private void applySpellcheck() {
        if (!editorReady || webView == null || webView.isDisposed()) return;
        webView.executeScript("setSpellcheck(" + spellcheckEnabled + ")", null);
    }

    private void syncModeRadios() {
        if (roRadio == null || roRadio.isDisposed()) return;
        roRadio.setSelection(editMode == EditMode.READ_ONLY);
        userRadio.setSelection(editMode == EditMode.USER);
        mcpRadio.setSelection(editMode == EditMode.MCP);
        updateModeRadioEnablement();
    }

    /**
     * While the user has unsaved edits in USER mode, lock out the read-only and MCP
     * modes so a mode switch cannot reload over / discard the in-progress edit.
     */
    private void updateModeRadioEnablement() {
        if (roRadio == null || roRadio.isDisposed()) return;
        boolean lockToUser = editMode == EditMode.USER && dirty;
        roRadio.setEnabled(!lockToUser);
        mcpRadio.setEnabled(!lockToUser);
    }

    /** Re-sync protection after the file path changes (e.g. Save As). Package-private for the subapp. */
    void refreshProtection() {
        applyEditMode();
    }

    /** Release any protection when the frame closes. Package-private for the subapp. */
    void releaseProtection() {
        if (protectedPath != null) {
            GlobalsSharedBetweenSubapps.unprotectFile(protectedPath);
            protectedPath = null;
        }
    }

    /** Point the watcher at the current file and run it only in MCP/read-only modes. */
    private void updateWatcher() {
        if (fileWatcher == null || filePath == null) return;
        if (!filePath.equals(fileWatcher.getFile())) {
            fileWatcher.watchFile(filePath);
        }
        if (editMode == EditMode.USER) {
            fileWatcher.stop();
        } else {
            fileWatcher.start();
            fileWatcher.checkNow();  // reload immediately on switch to MCP/read-only if already changed
        }
    }

    /** FileChangeWatcher callback: reload the document when it changes on disk. */
    private void onFileChangedExternally() {
        if (isDisposed() || editMode == EditMode.USER || !editorReady) return;
        log.info("Document changed on disk, reloading editor: {}", filePath);
        loadFileContent();
        if (statusHeader != null && !statusHeader.isDisposed()) statusHeader.flashReloadIndicator();
    }

    // ---- Notify a session (decoupled: depends only on the japp-core SessionNotifier interface) ----

    private SessionNotifier notifier() {
        App app = getApp();
        return app != null ? app.findSubapp(SessionNotifier.class) : null;
    }

    private void chooseNotifyTarget() {
        SessionNotifier n = notifier();
        if (n == null) { info("No notification service is available."); return; }
        List<SessionNotifier.Target> targets = n.listTargets();
        if (targets.isEmpty()) { info("No channel-enabled sessions to notify."); return; }

        Shell dlg = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        dlg.setText("Notify which session?");
        dlg.setLayout(new GridLayout(1, false));

        org.eclipse.swt.widgets.List list =
                new org.eclipse.swt.widgets.List(dlg, SWT.BORDER | SWT.SINGLE | SWT.V_SCROLL);
        GridData gd = new GridData(SWT.FILL, SWT.FILL, true, true);
        gd.widthHint = 340;
        gd.heightHint = 200;
        list.setLayoutData(gd);
        for (SessionNotifier.Target t : targets) list.add(t.label());
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).id().equals(notifyTargetId)) list.select(i);
        }

        Button ok = new Button(dlg, SWT.PUSH);
        ok.setText("Select");
        ok.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        ok.addListener(SWT.Selection, e -> {
            int idx = list.getSelectionIndex();
            if (idx >= 0) {
                notifyTargetId = targets.get(idx).id();
                saveCfg();
            }
            dlg.dispose();
        });

        dlg.setDefaultButton(ok);
        dlg.pack();
        dlg.open();
        Display d = dlg.getDisplay();
        while (!dlg.isDisposed()) {
            if (!d.readAndDispatch()) d.sleep();
        }
    }

    /**
     * Notify a CC session that this file changed — silently, and only when there is something to
     * tell. Used by the "Send Update" button and by the automatic switch to MCP mode.
     * <ul>
     *   <li>Target: the single open session if there is exactly one, else the saved choice if it
     *       is still open, else none (skip).</li>
     *   <li>Sends only if the file content actually changed since the last notification.</li>
     *   <li>No dialogs — the outcome is logged.</li>
     * </ul>
     */
    private void maybeSendUpdate() {
        SessionNotifier n = notifier();
        if (n == null || filePath == null) return;

        String target = resolveNotifyTarget(n);
        if (target == null) {
            log.debug("No notification target resolved for {}; nothing sent", filePath);
            return;
        }

        String content = currentFileContent();
        if (content == null || content.equals(lastNotifiedContent)) {
            log.info("File {} unchanged since last notification - no message sent", filePath);
            return;
        }

        n.notifyTarget(target, "file " + filePath.toAbsolutePath() + " is updated");
        lastNotifiedContent = content;
        log.info("Sent 'file updated' for {} to session {}", filePath, target);
    }

    /** The single open session if unambiguous, else the saved choice if still open, else null. */
    private String resolveNotifyTarget(SessionNotifier n) {
        List<SessionNotifier.Target> targets = n.listTargets();
        if (targets.size() == 1) return targets.get(0).id();
        for (SessionNotifier.Target t : targets) {
            if (t.id().equals(notifyTargetId)) return notifyTargetId;
        }
        return null;
    }

    private String currentFileContent() {
        try {
            return Files.readString(filePath);
        } catch (IOException e) {
            log.warn("Could not read {} for change detection", filePath, e);
            return null;
        }
    }

    private void info(String message) {
        MessageBox box = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
        box.setText("Notify");
        box.setMessage(message);
        box.open();
    }

    private void createMainContent() {
        sashForm = new SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Editor pane wraps a hidden find/replace bar above the webview,
        // mirroring the source pane, so the SashForm still has exactly two
        // children (editorPane, sourcePane).
        editorPane = new Composite(sashForm, SWT.NONE);
        GridLayout editorPaneLayout = new GridLayout(1, false);
        editorPaneLayout.marginWidth = 0;
        editorPaneLayout.marginHeight = 0;
        editorPaneLayout.verticalSpacing = 0;
        editorPane.setLayout(editorPaneLayout);

        createEditorFindBar(editorPane);

        Path userDataPath = getApp().getWorkingDirectory().resolve("data_runtime/webview2_tinymce");
        // Offline: TinyMCE and its plugins are served from disk; nothing from this view may reach the network.
        webView = new DS_WebView2(editorPane, SWT.NONE, this::onWebViewReady, userDataPath, true);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Source pane wraps a hidden find bar above the source text.
        sourcePane = new Composite(sashForm, SWT.NONE);
        GridLayout paneLayout = new GridLayout(1, false);
        paneLayout.marginWidth = 0;
        paneLayout.marginHeight = 0;
        paneLayout.verticalSpacing = 0;
        sourcePane.setLayout(paneLayout);

        createFindBar(sourcePane);

        sourceText = new StyledText(sourcePane, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER | SWT.READ_ONLY);
        sourceText.setWordWrap(false);
        sourceText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Ctrl+F in the source pane opens the find bar.
        sourceText.addListener(SWT.KeyDown, e -> {
            if ((e.stateMask & SWT.MOD1) != 0 && e.keyCode == 'f') {
                showFindBar();
                e.doit = false;
            }
        });

        sashForm.setWeights(new int[]{sashWeightEditor, sashWeightSource});
        sashForm.setMaximizedControl(editorPane);  // source hidden by default
    }

    // =========================================================================
    // Source View
    // =========================================================================

    private void toggleSourceView() {
        if (sourceVisible) {
            // Save weights before hiding
            int[] weights = sashForm.getWeights();
            sashWeightEditor = weights[0];
            sashWeightSource = weights[1];
            hideFindBar();
            sashForm.setMaximizedControl(editorPane);
            sourceVisible = false;
        } else {
            sashForm.setMaximizedControl(null);
            sashForm.setWeights(new int[]{sashWeightEditor, sashWeightSource});
            sourceVisible = true;
        }
    }

    private void refreshSource() {
        if (!editorReady) return;

        webView.executeScript("getSourceWithCaret()", result -> {
            if (result == null) return;
            getDisplay().asyncExec(() -> {
                try {
                    String json = mapper.readValue(result, String.class);
                    JsonNode node = mapper.readTree(json);
                    String html = node.path("html").asText("");
                    int caret = node.path("caret").asInt(-1);
                    sourceText.setText(html);
                    if (caret >= 0 && caret <= html.length()) {
                        sourceText.setSelection(caret, caret);
                        sourceText.showSelection();
                    }
                } catch (Exception e) {
                    log.error("Failed to refresh source", e);
                }
            });
        });
    }

    // =========================================================================
    // Source View - Find
    // =========================================================================

    private void createFindBar(Composite parent) {
        findBar = new Composite(parent, SWT.NONE);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.exclude = true;  // hidden by default
        findBar.setLayoutData(gd);
        findBar.setVisible(false);

        GridLayout layout = new GridLayout(5, false);
        layout.marginWidth = 8;
        layout.marginHeight = 4;
        findBar.setLayout(layout);

        Label findLabel = new Label(findBar, SWT.NONE);
        findLabel.setText("Find:");

        findText = new Text(findBar, SWT.BORDER | SWT.SINGLE);
        findText.setLayoutData(new GridData(200, SWT.DEFAULT));

        Button nextBtn = new Button(findBar, SWT.PUSH);
        nextBtn.setText("Next");
        nextBtn.setToolTipText("Find next (Enter / F3)");
        nextBtn.addListener(SWT.Selection, e -> findNext());

        Button prevBtn = new Button(findBar, SWT.PUSH);
        prevBtn.setText("Prev");
        prevBtn.setToolTipText("Find previous (Shift+Enter / Shift+F3)");
        prevBtn.addListener(SWT.Selection, e -> findPrevious());

        findStatus = new Label(findBar, SWT.NONE);
        findStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        findText.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                hideFindBar();
                e.doit = false;
            } else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR || e.keyCode == SWT.F3) {
                if ((e.stateMask & SWT.SHIFT) != 0) {
                    findPrevious();
                } else {
                    findNext();
                }
                e.doit = false;
            }
        });
    }

    private void showFindBar() {
        if (findBar == null || findBar.isDisposed()) return;
        if (!findBarVisible) {
            findBarVisible = true;
            GridData gd = (GridData) findBar.getLayoutData();
            gd.exclude = false;
            findBar.setVisible(true);
            sourcePane.layout(true);
        }
        // Seed the field with a single-line selection, if any.
        String sel = sourceText.getSelectionText();
        if (sel != null && !sel.isEmpty() && sel.indexOf('\n') < 0) {
            findText.setText(sel);
        }
        findText.setFocus();
        findText.selectAll();
    }

    private void hideFindBar() {
        if (findBar == null || findBar.isDisposed() || !findBarVisible) return;
        findBarVisible = false;
        GridData gd = (GridData) findBar.getLayoutData();
        gd.exclude = true;
        findBar.setVisible(false);
        sourcePane.layout(true);
        if (!sourceText.isDisposed()) sourceText.setFocus();
    }

    private void findNext() {
        if (findText == null || findText.isDisposed() || sourceText.isDisposed()) return;
        String term = findText.getText();
        if (term.isEmpty()) { findStatus.setText(""); return; }
        String hay = sourceText.getText().toLowerCase();
        String needle = term.toLowerCase();
        int from = sourceText.getSelection().y;  // end of current selection
        int idx = hay.indexOf(needle, from);
        if (idx < 0) idx = hay.indexOf(needle);  // wrap to start
        applyFindMatch(idx, term.length());
    }

    private void findPrevious() {
        if (findText == null || findText.isDisposed() || sourceText.isDisposed()) return;
        String term = findText.getText();
        if (term.isEmpty()) { findStatus.setText(""); return; }
        String hay = sourceText.getText().toLowerCase();
        String needle = term.toLowerCase();
        int before = sourceText.getSelection().x - 1;  // before current selection start
        int idx = before >= 0 ? hay.lastIndexOf(needle, before) : -1;
        if (idx < 0) idx = hay.lastIndexOf(needle);  // wrap to end
        applyFindMatch(idx, term.length());
    }

    private void applyFindMatch(int idx, int len) {
        if (idx < 0) {
            findStatus.setText("Not found");
            return;
        }
        findStatus.setText("");
        sourceText.setSelection(idx, idx + len);
        sourceText.showSelection();
    }

    // =========================================================================
    // Editor Find/Replace
    //
    // Drives the searchreplace plugin engine through the bridge (editorFind /
    // editorReplace / editorFindDone in editor_bridge.js). The plugin's own
    // dialog is disabled because closing it scrolled the document (its onClose
    // calls editor.focus()). This bar never forces editor focus, so the scroll
    // position survives; match navigation scrolls properly because the plugin's
    // find/next/prev paths scrollIntoView the current match themselves.
    // =========================================================================

    private void createEditorFindBar(Composite parent) {
        editorFindBar = new Composite(parent, SWT.NONE);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.exclude = true;  // hidden by default
        editorFindBar.setLayoutData(gd);
        editorFindBar.setVisible(false);

        GridLayout layout = new GridLayout(11, false);
        layout.marginWidth = 8;
        layout.marginHeight = 4;
        editorFindBar.setLayout(layout);

        Label findLabel = new Label(editorFindBar, SWT.NONE);
        findLabel.setText("Find:");

        editorFindText = new Text(editorFindBar, SWT.BORDER | SWT.SINGLE);
        editorFindText.setLayoutData(new GridData(160, SWT.DEFAULT));

        Button nextBtn = new Button(editorFindBar, SWT.PUSH);
        nextBtn.setText("Next");
        nextBtn.setToolTipText("Find next (Enter / F3)");
        nextBtn.addListener(SWT.Selection, e -> editorFindStep(true));

        Button prevBtn = new Button(editorFindBar, SWT.PUSH);
        prevBtn.setText("Prev");
        prevBtn.setToolTipText("Find previous (Shift+Enter / Shift+F3)");
        prevBtn.addListener(SWT.Selection, e -> editorFindStep(false));

        editorMatchCaseCheck = new Button(editorFindBar, SWT.CHECK);
        editorMatchCaseCheck.setText("Match case");

        Label replaceLabel = new Label(editorFindBar, SWT.NONE);
        replaceLabel.setText("Replace:");

        editorReplaceText = new Text(editorFindBar, SWT.BORDER | SWT.SINGLE);
        editorReplaceText.setLayoutData(new GridData(160, SWT.DEFAULT));

        editorReplaceBtn = new Button(editorFindBar, SWT.PUSH);
        editorReplaceBtn.setText("Replace");
        editorReplaceBtn.addListener(SWT.Selection, e -> editorReplace(false));

        editorReplaceAllBtn = new Button(editorFindBar, SWT.PUSH);
        editorReplaceAllBtn.setText("Replace All");
        editorReplaceAllBtn.addListener(SWT.Selection, e -> editorReplace(true));

        editorFindStatus = new Label(editorFindBar, SWT.NONE);
        editorFindStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Button closeBtn = new Button(editorFindBar, SWT.PUSH);
        closeBtn.setText("Close");
        closeBtn.setToolTipText("Close Find/Replace and clear search highlights");
        closeBtn.addListener(SWT.Selection, this::onEditorFindClose);

        editorFindText.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                hideEditorFindBar();
                e.doit = false;
            } else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR || e.keyCode == SWT.F3) {
                editorFindStep((e.stateMask & SWT.SHIFT) == 0);
                e.doit = false;
            }
        });
        editorReplaceText.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                hideEditorFindBar();
                e.doit = false;
            } else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) {
                editorReplace(false);
                e.doit = false;
            }
        });
    }

    private void showEditorFindBar() {
        if (editorFindBar == null || editorFindBar.isDisposed()) return;
        if (!editorFindBarVisible) {
            editorFindBarVisible = true;
            GridData gd = (GridData) editorFindBar.getLayoutData();
            gd.exclude = false;
            editorFindBar.setVisible(true);
            editorPane.layout(true);
        }
        boolean canReplace = editMode == EditMode.USER;
        editorReplaceText.setEnabled(canReplace);
        editorReplaceBtn.setEnabled(canReplace);
        editorReplaceAllBtn.setEnabled(canReplace);
        editorFindStatus.setText("");

        // Seed the find field from a single-line editor selection, then focus.
        webView.executeScript("getFindSeed()", result -> getDisplay().asyncExec(() -> {
            if (editorFindText == null || editorFindText.isDisposed()) return;
            String seed = parseStringResult(result);
            if (!seed.isEmpty()) {
                editorFindText.setText(seed);
            }
            editorFindText.setFocus();
            editorFindText.selectAll();
        }));
    }

    private void onEditorFindClose(Event event) {
        hideEditorFindBar();
    }

    private void hideEditorFindBar() {
        if (editorFindBar == null || editorFindBar.isDisposed() || !editorFindBarVisible) return;
        editorFindBarVisible = false;
        editorLastFindTerm = null;
        GridData gd = (GridData) editorFindBar.getLayoutData();
        gd.exclude = true;
        editorFindBar.setVisible(false);
        editorPane.layout(true);
        // End the plugin search session: unwraps markers, keeps selection.
        // No editor.focus() call here — that's what made the dialog jump.
        if (editorReady) {
            webView.executeScript("editorFindDone()", null);
        }
        webView.setFocusInBrowser();
    }

    /**
     * Next/Prev step, mirroring the plugin dialog's doFind: a changed term or
     * match-case option starts a new search session (reporting the match
     * count); otherwise the existing session just advances.
     */
    private void editorFindStep(boolean forward) {
        if (!editorReady || editorFindText == null || editorFindText.isDisposed()) return;
        String term = editorFindText.getText();
        if (term.isEmpty()) { editorFindStatus.setText(""); return; }
        boolean matchCase = editorMatchCaseCheck.getSelection();

        if (term.equals(editorLastFindTerm) && matchCase == editorLastMatchCase) {
            webView.executeScript(forward ? "editorFindNext()" : "editorFindPrev()", null);
            return;
        }

        webView.executeScript("editorFind('" + escapeForJs(term) + "', " + matchCase + ")",
                result -> getDisplay().asyncExec(() -> {
                    if (editorFindStatus == null || editorFindStatus.isDisposed()) return;
                    int count = parseIntResult(result);
                    if (count <= 0) {
                        editorLastFindTerm = null;
                        editorFindStatus.setText("Not found");
                    } else {
                        editorLastFindTerm = term;
                        editorLastMatchCase = matchCase;
                        editorFindStatus.setText(count + (count == 1 ? " match" : " matches"));
                    }
                }));
    }

    /** Replace the current match, or all matches. Starts the search session first if needed. */
    private void editorReplace(boolean all) {
        if (!editorReady || editMode != EditMode.USER) return;
        if (editorFindText == null || editorFindText.isDisposed()) return;
        String term = editorFindText.getText();
        if (term.isEmpty()) return;
        boolean matchCase = editorMatchCaseCheck.getSelection();

        if (term.equals(editorLastFindTerm) && matchCase == editorLastMatchCase) {
            runEditorReplace(all);
            return;
        }

        webView.executeScript("editorFind('" + escapeForJs(term) + "', " + matchCase + ")",
                result -> getDisplay().asyncExec(() -> {
                    if (editorFindStatus == null || editorFindStatus.isDisposed()) return;
                    int count = parseIntResult(result);
                    if (count <= 0) {
                        editorLastFindTerm = null;
                        editorFindStatus.setText("Not found");
                        return;
                    }
                    editorLastFindTerm = term;
                    editorLastMatchCase = matchCase;
                    runEditorReplace(all);
                }));
    }

    private void runEditorReplace(boolean all) {
        String replacement = editorReplaceText.getText();
        webView.executeScript("editorReplace('" + escapeForJs(replacement) + "', " + all + ")",
                result -> getDisplay().asyncExec(() -> {
                    if (editorFindStatus == null || editorFindStatus.isDisposed()) return;
                    boolean more = parseBooleanResult(result);
                    if (all) {
                        editorLastFindTerm = null;  // session consumed
                        editorFindStatus.setText("Replaced all");
                    } else if (!more) {
                        editorLastFindTerm = null;
                        editorFindStatus.setText("No more matches");
                    }
                }));
    }

    // executeScript returns the JS value JSON-encoded; null on script failure.

    private int parseIntResult(String result) {
        if (result == null) return 0;
        try { return mapper.readTree(result).asInt(0); } catch (Exception e) { return 0; }
    }

    private boolean parseBooleanResult(String result) {
        if (result == null) return false;
        try { return mapper.readTree(result).asBoolean(false); } catch (Exception e) { return false; }
    }

    private String parseStringResult(String result) {
        if (result == null) return "";
        try { return mapper.readTree(result).asText(""); } catch (Exception e) { return ""; }
    }

    private void assignDataIds() {
        if (!editorReady) return;

        String script = """
            (function() {
                var body = tinymce.activeEditor.getBody();
                var all = body.querySelectorAll('*');
                var maxId = 0;
                all.forEach(function(el) {
                    var id = el.getAttribute('data-id');
                    if (id) {
                        var n = parseInt(id.substring(1));
                        if (!isNaN(n) && n >= maxId) maxId = n + 1;
                    }
                });
                var count = 0;
                all.forEach(function(el) {
                    if (!el.getAttribute('data-id')) {
                        el.setAttribute('data-id', 'e' + maxId);
                        maxId++;
                        count++;
                    }
                });
                return count;
            })()
            """;

        webView.executeScript(script, result -> {
            log.debug("Assigned data-id to {} elements", result);
        });
    }

    private void autoNumberHeadings() {
        if (!editorReady) return;

        // The number label lives in a span marked with TinyMCE's official
        // "mceNonEditable" class (core since v6; bundled editor is v8). That
        // makes the span an atomic, non-editable island so the heading title
        // can never merge into it. Apply the class to new spans, and add it to
        // any existing spans that lack it (classList.add is idempotent).
        String script = """
            (function() {
                var ed = tinymce.activeEditor;
                var body = ed.getBody();
                var bookmark = ed.selection.getBookmark(2, true);
                var headingCount = 0;
                var spanCount = 0;
                ed.undoManager.transact(function() {
                    var headings = body.querySelectorAll('h2,h3,h4,h5,h6');
                    var counters = [0, 0, 0, 0, 0];
                    headings.forEach(function(h) {
                        var level = parseInt(h.tagName.substring(1));
                        var idx = level - 2;
                        counters[idx]++;
                        for (var i = idx + 1; i < counters.length; i++) counters[i] = 0;
                        var parts = [];
                        for (var i = 0; i <= idx; i++) parts.push(counters[i]);
                        var label = parts.join('.') + '. ';
                        var spans = h.querySelectorAll('span[data-an]');
                        if (spans.length === 0) {
                            var span = ed.getDoc().createElement('span');
                            span.setAttribute('data-an', '');
                            span.className = 'mceNonEditable';
                            span.textContent = label;
                            h.insertBefore(span, h.firstChild);
                            spanCount++;
                        } else {
                            spans.forEach(function(s) {
                                s.classList.add('mceNonEditable');
                                s.textContent = label;
                                spanCount++;
                            });
                        }
                        headingCount++;
                    });
                });
                ed.selection.moveToBookmark(bookmark);
                ed.setDirty(true);
                return headingCount + ':' + spanCount;
            })()
            """;

        webView.executeScript(script, result -> {
            log.debug("Auto-numbered headings (headings:spans) = {}", result);
        });
    }

    private void onWebViewReady() {
        webViewReadyTime = System.currentTimeMillis();
        log.debug("WebView2 ready for TinyMCE editor ({}ms since construct)", webViewReadyTime - constructTime);

        // Serve TinyMCE files from disk; every request outside the virtual host is refused by DS_WebView2.
        webView.restrictToVirtualHost(VIRTUAL_BASE, this::handleResourceRequest);

        // Listen for bridge messages from JS
        webView.addMessageListener(this::handleMessage);

        // Spelling suggestions: JS calls chrome.webview.hostObjects.sync.tmcSpell.suggest(word)
        // while building the context menu (must be synchronous). Registered before navigation.
        spellHost = new DS_HostObject("tmcSpell");
        spellHost.addMethod("suggest", args -> suggestSpelling(args.length > 0 ? String.valueOf(args[0]) : ""));
        webView.addHostObjectToScript("tmcSpell", spellHost);

        // Handle accelerator keys in Java
        webView.setAcceleratorKeyFilter((virtualKey, ctrl, shift, alt) -> {
            if (ctrl && virtualKey == 'S') {
                getDisplay().asyncExec(this::save);
                return false;
            }
            // Block browser reload accelerators (Ctrl+R, F5) so the editor
            // page is not navigated away and unsaved edits are not lost.
            if (ctrl && virtualKey == 'R') return false;
            if (virtualKey == 0x74) return false;
            return true;
        });

        // Navigate to editor page
        log.trace("Navigating to {}", VIRTUAL_BASE + "editor.html");
        webView.navigate(VIRTUAL_BASE + "editor.html");
    }

    // =========================================================================
    // Resource Interception
    // =========================================================================

    /** Only called for URIs under VIRTUAL_BASE; DS_WebView2 refuses everything else. */
    private void handleResourceRequest(DS_WebView2.WebResourceRequestInfo request) {
        long t0 = System.nanoTime();
        String uri = request.getUri();

        String relativePath = uri.substring(VIRTUAL_BASE.length());
        // Strip query string if present
        int queryIdx = relativePath.indexOf('?');
        if (queryIdx >= 0) relativePath = relativePath.substring(0, queryIdx);

        Path tinymceDir = subapp.getTinymceSrcDir();
        Path localFile = tinymceDir.resolve(relativePath).normalize();

        // Security: ensure path stays within tinymce dir
        if (!localFile.startsWith(tinymceDir)) {
            log.warn("Blocked path traversal attempt: {}", relativePath);
            request.setResponse(403, "Forbidden", "text/plain", "Forbidden".getBytes());
            return;
        }

        if (!Files.exists(localFile)) {
            log.trace("RESOURCE 404: {} ({}ms since ready)", relativePath, System.currentTimeMillis() - webViewReadyTime);
            request.setResponse(404, "Not Found", "text/plain", ("Not found: " + relativePath).getBytes());
            return;
        }

        try {
            byte[] body = Files.readAllBytes(localFile);
            String mimeType = getMimeType(relativePath);
            request.setResponse(200, "OK", mimeType, body);
            long elapsed = (System.nanoTime() - t0) / 1_000_000;
            log.trace("RESOURCE 200: {} ({} bytes, {}ms read, {}ms since ready)", relativePath, body.length, elapsed, System.currentTimeMillis() - webViewReadyTime);
        } catch (IOException e) {
            log.error("Failed to read resource: {}", localFile, e);
            request.setResponse(500, "Error", "text/plain", ("Error: " + e.getMessage()).getBytes());
        }
    }

    private String getMimeType(String path) {
        int dotIdx = path.lastIndexOf('.');
        if (dotIdx >= 0) {
            String ext = path.substring(dotIdx).toLowerCase();
            String mime = MIME_TYPES.get(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    // =========================================================================
    // JS -> Java Bridge Messages
    // =========================================================================

    private void handleMessage(String message) {
        try {
            JsonNode msg = mapper.readTree(message);
            String type = msg.has("type") ? msg.get("type").asText() : "";

            switch (type) {
                case "ready" -> onEditorReady();
                case "dirty" -> onDirtyChanged(msg.has("value") && msg.get("value").asBoolean());
                case "save" -> onSaveRequested();
                case "scroll" -> scrollTop = msg.path("value").asInt(scrollTop);
                case "find" -> getDisplay().asyncExec(() -> {
                    if (!isDisposed()) showEditorFindBar();
                });
                case "synctoc" -> getDisplay().asyncExec(() -> {
                    if (!isDisposed()) subapp.getTocFrame().refreshFor(this);
                });
                case "elogAnalyze" -> onElogAnalyze(msg.path("value"));
                case "elogEdit" -> onElogEdit(msg.path("value"));
                default -> log.debug("Unknown bridge message: {}", type);
            }
        } catch (Exception e) {
            log.error("Failed to parse bridge message: {}", message, e);
        }
    }

    /**
     * tmcSpell host-object callback (UI thread): JSON {"misspelled":bool,"suggestions":[..]}
     * for one word, or null when the Windows spell checker is unavailable (the page then
     * shows no spelling section). The checker is created on first use.
     */
    private String suggestSpelling(String word) {
        if (word.isEmpty() || winSpellFailed) return null;
        try {
            if (winSpell == null) {
                winSpell = DS_WinSpellChecker.forDefaultLocale();
                log.info("Spelling suggestions via Windows spell checker ({})", winSpell.getLanguageTag());
            }
            List<String> suggestions = winSpell.suggest(word);
            var node = mapper.createObjectNode();
            node.put("misspelled", suggestions != null);
            var arr = node.putArray("suggestions");
            if (suggestions != null) suggestions.forEach(arr::add);
            return mapper.writeValueAsString(node);
        } catch (Exception e) {
            winSpellFailed = true;
            log.error("Windows spell checker unavailable; spelling suggestions disabled", e);
            return null;
        }
    }

    // =========================================================================
    // Elog code blocks: colouring and editing through the ElogEditor subapp
    // =========================================================================

    /** The ElogEditor subapp while it is enabled here, else null: the page then gets no colouring and no editor. */
    private ElogEditorSubapp elogEditor() {
        ElogEditorSubapp elog = getApp().getSubapp(ElogEditorSubapp.class);
        return elog != null && elog.isServiceActive() ? elog : null;
    }

    /** The last analysis failure logged, so a service that is down costs one line and not one per block. */
    private String elogAnalysisError = "";

    /** ElogEditor's service became reachable or changed its grammar or projects: every block is coloured anew. */
    private final Runnable elogContextListener = () -> {
        if (isDisposed() || !editorReady) return;
        elogAnalysisError = "";
        webView.executeScript("elogReanalyzeAll()", null);
    };

    /** The page asks for the spans of one Elog block's text; the answer carries the request's sequence number back. */
    private void onElogAnalyze(JsonNode value) {
        ElogEditorSubapp elog = elogEditor();
        if (elog == null) return;
        if (!elog.isServerReachable()) return;  // no call while the service is down; the context listener asks again when it is up
        int index = value.path("index").asInt(-1);
        int seq = value.path("seq").asInt(-1);
        String text = value.path("text").asText("");
        Display display = getDisplay();
        elog.analyzeText(subapp.getElogEngine(), text).whenComplete((analysis, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (isDisposed() || !editorReady) return;
                if (failure != null) {
                    String message = String.valueOf(failure.getMessage());
                    if (!message.equals(elogAnalysisError)) log.debug("Elog code block analysis failed: {}", message);
                    elogAnalysisError = message;
                    return;
                }
                ArrayNode spans = mapper.createArrayNode();
                for (Analysis.Span span : analysis.spans()) {
                    spans.add(mapper.createArrayNode().add(span.start()).add(span.end()).add(span.ink()));
                }
                // Diagnostics ride along as spans: the error ink is the red wavy underline, warning its amber twin.
                for (Analysis.Finding finding : analysis.findings()) {
                    String ink = finding.severity().equals("warning") ? "warning" : "error";
                    spans.add(mapper.createArrayNode().add(finding.start()).add(finding.end()).add(ink));
                }
                webView.executeScript("elogBlockAnalyzed(" + index + ", " + seq + ", " + spans + ")", null);
            });
        });
    }

    /** "Edit in ElogEditor": the block's text opens in an ElogEditor tab whose Save writes it back into the block. */
    private void onElogEdit(JsonNode value) {
        int index = value.path("index").asInt(-1);
        String text = value.path("text").asText("");
        getDisplay().asyncExec(() -> {
            if (isDisposed()) return;
            ElogEditorSubapp elog = elogEditor();
            if (elog == null) {
                MessageBox box = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
                box.setText("Edit in ElogEditor");
                box.setMessage("Enable the ElogEditor subapp (Options → Subapps) to edit Elog code blocks.");
                box.open();
                return;
            }
            String title = getTitle().replace("*", "") + " · block " + (index + 1);
            String[] original = { text };
            elog.openLinked(title, text, subapp.getElogEngine(), edited -> writeElogBlock(index, original, edited));
        });
    }

    /**
     * Save from the linked tab. The page replaces the block found by index and by the text it was
     * opened with (or last written); a block changed in TinyMCE meanwhile is refused with a message.
     */
    private void writeElogBlock(int index, String[] original, String edited) {
        if (isDisposed() || !editorReady) {
            showElogWriteError("The TinyMCE document is closed. Use Save as to keep the text.");
            return;
        }
        String script = "elogSetBlockText(" + index + ", " + jsonText(original[0]) + ", " + jsonText(edited) + ")";
        webView.executeScript(script, result -> getDisplay().asyncExec(() -> {
            if (isDisposed()) return;
            if ("true".equals(result)) original[0] = edited;
            else showElogWriteError("The code block was changed in TinyMCE since it was opened; the text was not written back. Use Save as to keep it.");
        }));
    }

    private void showElogWriteError(String message) {
        Shell shell = getDisplay().getActiveShell();
        if (shell == null) return;
        MessageBox box = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
        box.setText("Edit in ElogEditor");
        box.setMessage(message);
        box.open();
    }

    private static String jsonText(String text) {
        return mapper.getNodeFactory().textNode(text).toString();
    }

    /** Seed the scroll position to apply once the document loads (pinned-frame restore). */
    void restoreScrollTop(int y) {
        pendingScrollTop = y;
    }

    /**
     * Restore the spellcheck state from a pinned-frame suffix. Updates the checkbox now;
     * the editor itself is updated by {@link #applySpellcheck()} (a no-op until the editor
     * is ready, then re-applied from {@link #onEditorReady()}).
     */
    void restoreSpellcheck(boolean enabled) {
        spellcheckEnabled = enabled;
        if (spellcheckCheck != null && !spellcheckCheck.isDisposed()) {
            spellcheckCheck.setSelection(enabled);
        }
        applySpellcheck();
    }

    private void onEditorReady() {
        long now = System.currentTimeMillis();
        log.debug("TinyMCE editor ready ({}ms since WebView2 ready, {}ms total)", now - webViewReadyTime, now - constructTime);
        editorReady = true;
        getDisplay().asyncExec(() -> {
            loadFileContent();
            applyEditMode();  // WebView is ready now, so apply the editor read-only state too
            applySpellcheck();  // apply persisted spellcheck state now the editor exists
            subapp.getTocFrame().refreshFor(this);
            updateSaveState();  // the editor can produce content now, so Save As is available
        });
    }

    private void onDirtyChanged(boolean newDirty) {
        getDisplay().asyncExec(() -> {
            if (dirty != newDirty) {
                dirty = newDirty;
                updateTabText();
                updateModeRadioEnablement();
                updateSaveState();
                if (dirty) {
                    startBackupTimer();
                } else {
                    stopBackupTimer();
                }
            }
        });
    }

    private void startBackupTimer() {
        if (backupTimerScheduled) return;
        backupTimerScheduled = true;
        getDisplay().timerExec(BACKUP_INTERVAL_MS, backupTick);
    }

    private void stopBackupTimer() {
        if (!backupTimerScheduled) return;
        backupTimerScheduled = false;
        getDisplay().timerExec(-1, backupTick);
    }

    private void onBackupTick() {
        backupTimerScheduled = false;
        if (isDisposed()) return;
        if (!dirty) return;
        writeBackup();
        startBackupTimer();
    }

    private void writeBackup() {
        if (filePath == null) return;
        if (!editorReady) return;
        webView.executeScript("getContentForSave()", result -> {
            if (result == null) return;
            getDisplay().asyncExec(() -> {
                if (isDisposed()) return;
                try {
                    String body = mapper.readValue(result, String.class);
                    if (body.equals(lastBackupContent)) {
                        log.trace("Backup skipped, content unchanged: {}", filePath);
                        return;
                    }
                    TinyMceBackup.write(getApp().getWorkingDirectory(), filePath, body);
                    lastBackupContent = body;
                } catch (Exception e) {
                    log.error("Backup failed for {}", filePath, e);
                }
            });
        });
    }

    private void onSaveRequested() {
        getDisplay().asyncExec(this::save);
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    private void loadFileContent() {
        if (filePath == null || !Files.exists(filePath)) return;

        try {
            String fileContent = Files.readString(filePath);
            String body = TinyMceEnvelope.unwrap(fileContent);
            String escaped = escapeForJs(body);
            webView.executeScript("setContent('" + escaped + "')", null);
            if (pendingScrollTop >= 0) {
                webView.executeScript("setScrollTop(" + pendingScrollTop + ")", null);
                scrollTop = pendingScrollTop;
                pendingScrollTop = -1;
            }
            log.trace("Loaded file: {}", filePath);
            TinyMceBackup.write(getApp().getWorkingDirectory(), filePath, body);
            lastBackupContent = body;
            if (statusHeader != null && !statusHeader.isDisposed()) statusHeader.updateTimestamp(filePath);
        } catch (IOException e) {
            log.error("Failed to load file: {}", filePath, e);
        }
    }

    private void save() {
        save(() -> {});
    }

    @Override
    public void save(Runnable onComplete) {
        log.debug("save() called, filePath={}", filePath);
        if (!editorReady) {
            // The content comes from the page; without it a Save As would assign a path and
            // then write nothing, leaving the frame bound to a file that was never created.
            log.warn("save() ignored, editor not ready: {}", filePath != null ? filePath : "Untitled-" + untitledNumber);
            onComplete.run();
            return;
        }
        if (filePath == null) {
            Path chosen = promptForSavePath("Untitled-" + untitledNumber + ".html", null);
            if (chosen == null) {
                onComplete.run();
                return;
            }
            filePath = chosen;
            subapp.onPathAssigned(this, filePath);
            updateTabText();
            writeToDisk(true, onComplete);
        } else {
            writeToDisk(false, onComplete);
        }
    }

    private Path promptForSavePath(String defaultName, Path defaultDir) {
        FileDialog dialog = new FileDialog(getApp().getShell(), SWT.SAVE);
        dialog.setOverwrite(true);
        dialog.setFilterNames(new String[]{"HTML Files", "All Files"});
        dialog.setFilterExtensions(new String[]{"*.html;*.htm", "*.*"});
        dialog.setFileName(defaultName);
        if (defaultDir != null) dialog.setFilterPath(defaultDir.toString());
        String result = dialog.open();
        return result == null ? null : Path.of(result);
    }

    private void writeToDisk(boolean isNewPath, Runnable onComplete) {
        webView.executeScript("getContentForSave()", result -> {
            if (result == null) {
                log.error("getContentForSave() returned null");
                getDisplay().asyncExec(onComplete);
                return;
            }

            getDisplay().asyncExec(() -> {
                try {
                    String body = mapper.readValue(result, String.class);
                    Files.writeString(filePath, TinyMceEnvelope.wrap(body));
                    dirty = false;
                    updateTabText();
                    updateModeRadioEnablement();
                    updateSaveState();
                    webView.executeScript("setDirty(false)", null);
                    log.info("Saved file: {}", filePath);
                    if (isNewPath) {
                        TinyMceBackup.write(getApp().getWorkingDirectory(), filePath, body);
                        lastBackupContent = body;
                    }
                    subapp.getTocFrame().refreshFor(this);
                } catch (Exception e) {
                    log.error("Failed to save file: {}", filePath, e);
                } finally {
                    onComplete.run();
                }
            });
        });
    }

    @Override
    public boolean isDirty() {
        return dirty;
    }

    @Override
    public void revertToSaved() {
        if (filePath != null && Files.exists(filePath)) {
            loadFileContent();
        } else {
            webView.executeScript("setContent('')", null);
        }
        dirty = false;
        updateTabText();
        updateModeRadioEnablement();
        updateSaveState();
    }

    /**
     * The application's Save and Save As (toolbar, File menu, Ctrl+S outside the page) are this
     * document's while it holds focus: Save only while there is something to write and this editor
     * is the one allowed to write it, Save As as soon as the page can hand over content.
     * <p>
     * Called from everything that moves one of those conditions: focus, editor readiness, the dirty
     * flag, a completed write, a revert, and an edit-mode switch.
     */
    private void updateSaveState() {
        if (isDisposed() || getFrameState() != FrameState.ACTIVE_FOCUS) return;
        getApp().setSaveHandler(editorReady && dirty && editMode == EditMode.USER ? this::save : null);
        getApp().getMenu().setSaveAsHandler(editorReady ? this::saveAs : null);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.gainedFocus()) {
            updateSaveState();
            subapp.getTocFrame().register(this);
            SnippetsFrame.registerSnippetTarget(this);
        }
        if (t.lostFocus()) {
            getApp().setSaveHandler(null);
            getApp().getMenu().setSaveAsHandler(null);
        }
        if (fileWatcher != null) {
            if (t.becameVisible() && editMode != EditMode.USER) {
                fileWatcher.start();
                fileWatcher.checkNow();  // pick up background changes immediately on activation
            } else if (t.becameHidden()) {
                fileWatcher.stop();
            }
        }
    }

    /**
     * Unsaved-changes prompt for a closing tab, done here rather than by the framework's
     * canClose() (ContentFrame.java:196): that one calls save() and asks isDirty() straight
     * after, which for this editor is still true — the page returns the document
     * asynchronously — so every "Save" would write the file and then veto its own close.
     * Instead the close is vetoed now and repeated from the save callback.
     * <p>
     * The app-shutdown path goes through prepareForExit() (ContentFrame.java:241), which is
     * callback-driven and already handles an async save.
     */
    @Override
    public boolean canClose() {
        if (!isDirty()) return true;

        UnsavedChangesDialog dialog = new UnsavedChangesDialog(getShell(), getTitle().replace("*", ""));
        switch (dialog.open()) {
            case DISCARD -> { return true; }
            case SAVE -> save(() -> {
                if (isDisposed() || isDirty()) return;  // save failed or was cancelled: the tab stays
                handleCloseRequest();
            });
            case CANCEL -> { }
        }
        return false;
    }

    @Override
    public void handleCloseRequest() {
        // By the time we get here, the close has already been approved by canClose() above
        // or by prepareForExit() (ContentFrame.java:241).
        stopBackupTimer();
        subapp.getTocFrame().deregister(this);
        if (SnippetsFrame.getSnippetTarget() == this) {
            SnippetsFrame.registerSnippetTarget(null);
        }
        super.handleCloseRequest();
        dispose();
    }

    private void saveAs() {
        String defaultName = filePath != null
                ? filePath.getFileName().toString()
                : "Untitled-" + untitledNumber + ".html";
        Path defaultDir = filePath != null ? filePath.getParent() : null;
        Path chosen = promptForSavePath(defaultName, defaultDir);
        if (chosen == null) return;

        boolean isNewPath = !chosen.equals(filePath);
        if (isNewPath) {
            filePath = chosen;
            subapp.onPathAssigned(this, filePath);
            updateTabText();
        }
        writeToDisk(isNewPath, () -> {});
    }

    private static String escapeForJs(String s) {
        return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
