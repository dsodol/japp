package com.sodol.japp.subapps.elog_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.japp.elog.Analysis;
import com.sodol.japp.elog.AssistResult;
import com.sodol.japp.elog.CheckReport;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogProjectRegistry;
import com.sodol.japp.elog.ElogShortcuts;
import com.sodol.japp.elog.ElogWebClient;
import com.sodol.japp.elog.Project;
import com.sodol.infra.SandboxRegistry;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * The Elog editor inside HeadlessRider. Documents, files, backups, projects and the MCP
 * guided-reading tools live here; everything that reads Elog (grammar, index, assistance, check)
 * is asked of ElogIdeWeb, the language service running as its own process on this machine.
 *
 * <p>Projects are registered here, in {@code ElogProjects.json} written by this subapp and read by
 * ElogIdeWeb, whose poll picks the file up when it changes. Status, file counts and index errors
 * come back through the status route, polled every two seconds along with the grammar revision:
 * when the service replaced its grammar every open editor is re-analyzed. When the service is
 * unreachable, editing and saving keep working; colouring stays as it was and the status bar says so.
 */
public class ElogEditorSubapp extends Subapp implements DS_SingleRowCfg, McpToolContributor {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int POLL_MS = 2000;
    public static final String DEFAULT_SERVER_URL = "http://127.0.0.1:9610";

    /** ElogIdeWeb, the language service: grammar, index, assistance and check live there. */
    @DS_ORM @DS_Label("ElogIdeWeb server URL") protected String serverUrl = DEFAULT_SERVER_URL;
    /** Where ElogProjects.json lives: the application's cloud storage directory, or a file chosen in Options. */
    public enum ProjectsFileLocation { CLOUD_STORAGE, CUSTOM }

    /**
     * Project registrations, written here and read by ElogIdeWeb (point its Options -> Projects file
     * at it). Both location fields are hidden from the generated form and drawn as a radio choice in
     * createOptionsDlgCfgUI.
     */
    @DS_ORM @DS_No_UI_Gen protected ProjectsFileLocation projectsFileLocation = ProjectsFileLocation.CLOUD_STORAGE;
    /** The custom location, used only when the location is CUSTOM; a relative path is resolved against the working directory. */
    @DS_ORM @DS_No_UI_Gen protected Path projectsFile;
    @DS_ORM protected int tabWidth = 4;
    /** Extra space between lines as a percentage of the font's line height. */
    @DS_ORM protected int lineSpacingPercent = 25;
    /** Pause after the last edit before the source is sent for analysis and recolored. */
    @DS_ORM protected int analysisDelayMs = 500;
    @DS_ORM protected boolean matchCaseSearch;
    @DS_ORM protected FontDataCfg editorFont = new FontDataCfg();
    @DS_ORM protected boolean fontLigatures;
    @DS_ORM protected String keywordColor = "#000080";
    @DS_ORM protected String predicateColor = "#660E7A";
    @DS_ORM protected String commentColor = "#667766";
    @DS_ORM protected String stringColor = "#067D17";
    @DS_ORM protected String numberColor = "#1750A5";
    @DS_ORM protected String operatorColor = "#505050";
    @DS_ORM protected String lastDirectory = "";
    /** Directory holding editor.html, editor_bridge.js and the CodeMirror files; ElogIdeWeb serves the same files for its page. */
    @DS_ORM protected String editorResourceDirectory = "data/elog_editor";
    /** Expanded rows of the projects tree, one node key per line, so the tree reopens as it was left. */
    @DS_ORM @DS_No_UI_Gen protected String projectsTreeExpanded = "";
    /** Live diagnostics painted while typing, chosen in the editor's context menu: off, keywords, or names (keywords and names). */
    @DS_ORM @DS_No_UI_Gen protected String liveDiagnostics = "names";
    /** Run and debug frame: each step's rule is shown in the editor. */
    @DS_ORM @DS_No_UI_Gen protected boolean debugFollowRule = true;
    /** Run and debug frame: the Plato engine's extension, the questions as imperative needs (run setting questions=need). */
    @DS_ORM @DS_No_UI_Gen protected boolean debugNeeds;
    /** Run and Debug: what is loaded with the document, chosen on the editors' toolbars: file (the syslib and the document) or project. */
    @DS_ORM @DS_No_UI_Gen protected String runScope = "file";
    /** Run and debug frame: the facts are grouped under the values they are about. */
    @DS_ORM @DS_No_UI_Gen protected boolean debugGroupByValue;
    /** Run and debug frame: the weights of the step pane and the tabs, "40,60". */
    @DS_ORM @DS_No_UI_Gen protected String debugSash = "40,60";

    private final ElogWebClient client = new ElogWebClient(this::serverUrl);
    private final Map<Path, ElogEditorFrame> openFiles = new LinkedHashMap<>();
    /** Where the caret has been, across files: Back and Forward on every editor's toolbar. */
    private final ElogNavigationHistory navigation = new ElogNavigationHistory();
    /** Check frames by project id. */
    private final Map<String, ElogCheckFrame> checkFrames = new LinkedHashMap<>();
    private final List<MenuItem> menuItems = new ArrayList<>();
    private final BiPredicate<Path, Integer> fileOpenHandler = this::openFromBrowser;
    private final BiConsumer<Menu, Path> contextMenuExtender = this::addNewFileMenuItem;
    private final Runnable pollTimer = this::poll;
    private final ElogProjectsFrame projectsFrame;
    private final ElogDebugFrame debugFrame;
    private ToolbarButton toolbarButton;
    private boolean active;
    private List<Project> projects = List.of();
    private String projectConfigError = "";
    /** Bumped when project, grammar or service context changes; earlier replies are discarded. */
    private int contextRevision;
    /** Keyword shortcuts from ElogShortcuts.txt in the configuration directory, re-read by the poll when the file changes. */
    private Map<String, String> shortcuts = Map.of();
    private long shortcutsStamp = -1;

    // ---- last known state of the language service, refreshed by the poll ----
    private boolean serverReachable;
    private String serverError = "ElogIdeWeb not contacted yet";
    private JsonNode serverStatus = JSON.createObjectNode();
    private List<ElogWebClient.EngineInfo> engines = List.of();
    private final Map<String, Long> grammarRevisions = new HashMap<>();
    private final Map<String, Long> indexRevisions = new HashMap<>();
    private boolean statusPending;
    /** Other subapps' frames that colour Elog text (TinyMCE code blocks), told when the analysis context changes. */
    private final List<Runnable> contextListeners = new ArrayList<>();

    public ElogEditorSubapp(App app) {
        super(app);
        editorFont.fromFontData(app.getDefaultMonospacedFontDataCfg().toFontData());
        projectsFrame = new ElogProjectsFrame(this);  // singleton, hidden in staging until shown
        debugFrame = new ElogDebugFrame(this);        // singleton: the run output and the debugger
    }

    @Override
    public void initSubapp() {
        loadCfg(settingsPath());
        tabWidth = Math.max(1, Math.min(tabWidth, 16));
        if ("../elog_ide/data/elog_editor".equals(editorResourceDirectory)) {
            // The resources moved into this project on 2026-09-12; settings written before then still name the old place.
            editorResourceDirectory = "data/elog_editor";
            saveCfg(settingsPath());
            log.info("Editor resource directory setting moved to {}", editorResourceDirectory);
        }
        projectsFrame.setExpandedKeys(projectsTreeExpanded);
        debugFrame.applySettings();
        loadShortcuts();
        loadProjects();
        active = true;
        projectsFrame.refresh();
        Menu newMenu = app.getMenu().getNewMenu();
        addMenuItem(newMenu, "ElogEditor document", this::createNew);
        addMenuItem(newMenu, "Elog projects", this::showProjects);
        addMenuItem(newMenu, "Elog run and debug", this::showDebugger);
        addMenuItem(app.getMenu().getFileMenu(), "Open in ElogEditor...", this::openDialog);
        addMenuItem(app.getMenu().getFileMenu(), "Reindex Elog projects", this::reindexProjects);
        addMenuItem(app.getMenu().getFileMenu(), "Reload Elog grammar", this::reloadGrammar);
        addMenuItem(app.getMenu().getFileMenu(), "Edit Elog keyword shortcuts", this::editShortcuts);
        toolbarButton = app.getToolbar().getSubappsSection().addButton("EL", "ElogEditor: new document", this::createNew);
        app.getdefaultSubapp().getFileBrowserFrame().addFileOpenHandler(fileOpenHandler, ".elog");
        app.getdefaultSubapp().getFileBrowserFrame().addContextMenuExtender(contextMenuExtender);
        poll();
        log.info("ElogEditor initialized; language service at {}, projects in {}", serverUrl(), projectsPath());
    }

    private void addMenuItem(Menu menu, String label, Runnable action) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText(label);
        item.setData(action);
        item.addListener(SWT.Selection, this::runMenuAction);
        menuItems.add(item);
    }

    private void runMenuAction(Event event) {
        ((Runnable) event.widget.getData()).run();
    }

    private Path settingsPath() {
        return app.getConfigDirectory().resolve("ElogEditor.json");
    }

    /** The server URL without a trailing slash, so routes can be appended. */
    String serverUrl() {
        String url = serverUrl == null ? "" : serverUrl.strip();
        if (url.isEmpty()) url = DEFAULT_SERVER_URL;
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    @Override
    public String getOptionsDlgTabName() { return "ElogEditor"; }

    @Override
    public String getMenuLabel() { return "ElogEditor"; }

    @Override
    public boolean canCreateNew() { return true; }

    /**
     * Options tab: the projects file location as a radio choice above the generated form. The two
     * location fields are hidden from the generator and written by this UI's apply(); the generated
     * form applies the rest.
     */
    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        Group group = new Group(parent, SWT.SHADOW_ETCHED_IN);
        group.setText("Projects file  (ElogProjects.json, shared with ElogIdeWeb)");
        GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = 10;
        layout.marginHeight = 10;
        group.setLayout(layout);
        group.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1));

        Button cloud = new Button(group, SWT.RADIO);
        cloud.setText("Cloud storage dir (default)   " + cloudProjectsPath());
        cloud.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        Button custom = new Button(group, SWT.RADIO);
        custom.setText("Custom location");
        Text customField = new Text(group, SWT.BORDER);
        GridData fieldData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        fieldData.minimumWidth = 250;
        customField.setLayoutData(fieldData);
        customField.setText(projectsFile == null ? "" : projectsFile.toString());
        Button browse = ElogProjectForm.button(group, "Browse...", () -> {
            FileDialog dialog = new FileDialog(parent.getShell(), SWT.SAVE);
            dialog.setText("Elog projects file");
            dialog.setFilterExtensions(new String[]{"*.json"});
            dialog.setFilterNames(new String[]{"JSON files (*.json)"});
            dialog.setOverwrite(false);
            String typed = customField.getText().strip();
            Path current = typed.isEmpty() ? cloudProjectsPath() : app.getWorkingDirectory().resolve(typed).normalize();
            if (current.getParent() != null) dialog.setFilterPath(current.getParent().toString());
            dialog.setFileName(current.getFileName().toString());
            String selected = dialog.open();
            if (selected != null) customField.setText(selected);
        });

        boolean isCustom = projectsFileLocation == ProjectsFileLocation.CUSTOM;
        cloud.setSelection(!isCustom);
        custom.setSelection(isCustom);
        Listener modeChanged = e -> {
            customField.setEnabled(custom.getSelection());
            browse.setEnabled(custom.getSelection());
        };
        cloud.addListener(SWT.Selection, modeChanged);
        custom.addListener(SWT.Selection, modeChanged);
        modeChanged.handleEvent(null);

        CfgUI generated = CfgEditUtils.generateUIFromCfg(parent, getOptionsDlgTabName(), this);
        return new CfgUI(group) {
            @Override
            public void apply() {
                generated.apply();
                projectsFileLocation = custom.getSelection() ? ProjectsFileLocation.CUSTOM : ProjectsFileLocation.CLOUD_STORAGE;
                String text = customField.getText().strip();
                projectsFile = text.isEmpty() ? null : Path.of(text);
            }
        };
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        String previousUrl = serverUrl();
        Path previousProjects = projectsPath();
        super.onOptionsDlgApply(cfgUI);
        tabWidth = Math.max(1, Math.min(tabWidth, 16));
        saveCfg(settingsPath());
        onAppConfigChanged();
        if (!previousProjects.equals(projectsPath())) {
            loadProjects();
            contextRevision++;
            for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
            for (ElogCheckFrame frame : List.copyOf(checkFrames.values())) frame.projectsChanged();
            projectsFrame.refresh();
        }
        if (!previousUrl.equals(serverUrl())) {
            log.info("ElogIdeWeb URL changed to {}", serverUrl());
            serverReachable = false;
            serverError = "ElogIdeWeb not contacted yet";
            grammarRevisions.clear();
            indexRevisions.clear();
            refreshStatus();
        }
    }

    @Override
    public void saveSubapp() {
        saveCfg(settingsPath());
    }

    void setFontLigatures(boolean enabled) {
        fontLigatures = enabled;
        saveSubapp();
        onAppConfigChanged();
        log.debug("ElogEditor font ligatures: {}", enabled);
    }

    // =========================================================================
    // Polling the language service
    // =========================================================================

    private void poll() {
        if (!active || app.getDisplay().isDisposed()) return;
        app.getDisplay().timerExec(POLL_MS, pollTimer);
        for (ElogEditorFrame frame : editorFrames()) {
            frame.refreshSessions();
            if (frame.isMcpMode() || frame.getFrameState().isVisible()) frame.checkExternalChange();
        }
        if (loadShortcuts()) for (ElogEditorFrame frame : editorFrames()) frame.pushOptions();
        refreshStatus();
    }

    // =========================================================================
    // Keyword shortcuts
    // =========================================================================

    private Path shortcutsPath() {
        return app.getConfigDirectory().resolve(ElogShortcuts.FILE_NAME);
    }

    /** Re-read the shortcuts file when it changed since the last look; true when the table was replaced. */
    private boolean loadShortcuts() {
        Path file = shortcutsPath();
        try {
            ElogShortcuts.writeDefaultsIfMissing(file);
        } catch (IOException ex) {
            log.warn("Cannot create {}: {}", file, ex.getMessage());
        }
        long stamp = ElogShortcuts.stamp(file);
        if (stamp == shortcutsStamp) return false;
        shortcutsStamp = stamp;
        shortcuts = ElogShortcuts.load(file);
        log.debug("Elog keyword shortcuts: {} from {}", shortcuts.size(), file);
        return true;
    }

    /** The table the editor pages expand on Tab; see ElogShortcuts. */
    Map<String, String> shortcuts() { return shortcuts; }

    /** File → Edit Elog keyword shortcuts: the file opens in the system's text editor; the poll picks the change up. */
    private void editShortcuts() {
        Path file = shortcutsPath();
        try {
            ElogShortcuts.writeDefaultsIfMissing(file);
        } catch (IOException ex) {
            showError("Cannot create the shortcuts file", file + "\n\n" + ex.getMessage());
            return;
        }
        if (!org.eclipse.swt.program.Program.launch(file.toString())) {
            showError("Cannot open the shortcuts file", "No application is associated with\n" + file);
        }
    }

    /** Ask the service for its status; the answer is applied on the SWT thread. One request at a time. */
    private void refreshStatus() {
        if (statusPending || !active) return;
        statusPending = true;
        Display display = app.getDisplay();
        client.status().whenComplete((status, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                statusPending = false;
                if (!active) return;
                if (failure != null) statusFailed(failure);
                else statusReceived(status);
            });
        });
    }

    private void statusReceived(JsonNode status) {
        boolean wasReachable = serverReachable;
        boolean contextChanged = !ElogWebClient.analysisContext(serverStatus).equals(ElogWebClient.analysisContext(status));
        serverReachable = true;
        serverError = "";
        serverStatus = status;
        engines = ElogWebClient.engines(status);
        boolean grammarChanged = false;
        boolean indexChanged = false;
        for (ElogWebClient.EngineInfo engine : engines) {
            Long grammar = grammarRevisions.put(engine.version(), engine.grammarRevision());
            if (grammar == null || grammar != engine.grammarRevision()) grammarChanged = true;
            Long index = indexRevisions.put(engine.version(), engine.indexRevision());
            if (index == null || index != engine.indexRevision()) indexChanged = true;
        }
        if (!wasReachable) log.info("ElogIdeWeb reachable at {}: {} engine(s)", serverUrl(), engines.size());
        if (grammarChanged || contextChanged || !wasReachable) {
            contextRevision++;
            log.debug("ElogIdeWeb analysis context changed (grammar={}, projects/service={}, reconnected={}); re-analyzing {} editor(s)",
                    grammarChanged, contextChanged, !wasReachable, editorFrames().size());
            for (ElogEditorFrame frame : editorFrames()) frame.requestAnalysis();
            for (Runnable listener : List.copyOf(contextListeners)) listener.run();
        }
        if (grammarChanged || contextChanged || indexChanged || !wasReachable) {
            for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
            projectsFrame.refreshStatus();
        }
    }

    private void statusFailed(Throwable failure) {
        String message = client.describe(failure);
        boolean changed = serverReachable || !message.equals(serverError);
        serverReachable = false;
        serverError = message;
        if (!changed) return;
        contextRevision++;
        log.warn("ElogIdeWeb status failed: {}", message);
        for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
        projectsFrame.refreshStatus();
    }

    /** A call other than the status poll failed: an unreachable service is noted at once, a refusal is not. */
    private void noteFailure(Throwable failure) {
        if (ElogWebClient.isUnreachable(failure)) statusFailed(failure);
    }

    // =========================================================================
    // What frames ask about the service and the projects
    // =========================================================================

    /** First line for status bars; further lines carry the error. */
    String grammarStatus() {
        if (!serverReachable) return serverError;
        ElogWebClient.EngineInfo engine = defaultEngine();
        return engine == null ? NO_ENGINE : engine.grammarStatus();
    }

    /** What the status bar and the assistance say while the service runs without an engine. */
    static final String NO_ENGINE = "No engine registered in ElogIdeWeb";

    /** Engine versions the service offers, default first; empty while unreachable. */
    List<ElogWebClient.EngineInfo> engines() { return engines; }

    private ElogWebClient.EngineInfo defaultEngine() {
        for (ElogWebClient.EngineInfo engine : engines) if (engine.isDefault()) return engine;
        return engines.isEmpty() ? null : engines.get(0);
    }

    /** The service's default syslib, shown by the project form; null when none or unreachable. */
    Path defaultSyslibDir() {
        String directory = serverStatus.path("defaultSyslib").asText("");
        return directory.isEmpty() ? null : Path.of(directory);
    }

    /** Projects as registered here; a null syslib means "use the service's default". */
    List<Project> projects() { return projects; }

    /** The registered project with this id, or null once it has been removed. */
    Project project(String id) {
        for (Project project : projects) if (project.id().equals(id)) return project;
        return null;
    }

    private JsonNode serverProject(String id) {
        for (JsonNode project : serverStatus.path("projects")) {
            if (project.path("id").asText("").equals(id)) return project;
        }
        return null;
    }

    String projectStatus(Project project) {
        if (!projectConfigError.isEmpty()) return projectConfigError;
        if (!serverReachable) return serverError;
        JsonNode node = serverProject(project.id());
        return node == null ? "Indexing…" : node.path("status").asText("");
    }

    String projectErrors(Project project) {
        JsonNode node = serverProject(project.id());
        if (node == null) return "";
        List<String> errors = new ArrayList<>();
        for (JsonNode error : node.path("errors")) errors.add(error.asText());
        return String.join("\n", errors);
    }

    /** The registrations with the service's default syslib filled in, so library files find their project. */
    private List<Project> effectiveProjects() {
        Path defaultSyslib = defaultSyslibDir();
        if (defaultSyslib == null) return projects;
        List<Project> result = new ArrayList<>();
        for (Project project : projects) result.add(project.syslib() == null ? project.withSyslib(defaultSyslib) : project);
        return List.copyOf(result);
    }

    String projectStatus(Path file, String preferredId) {
        Project project = Project.forFile(effectiveProjects(), file, preferredId);
        if (project == null) return "Standalone";
        return project.name() + " — " + projectStatus(project);
    }

    String contextProjectId(Path file, String preferredId) {
        Project project = Project.forFile(effectiveProjects(), file, preferredId);
        return project == null ? "" : project.id();
    }

    String projectConfigurationError() { return projectConfigError; }

    // =========================================================================
    // Language service calls; results are applied on the SWT thread under the frame's guards
    // =========================================================================

    /** Colouring of {@code source} for {@code frame}; applied only while the frame is still at {@code revision}. */
    void analyze(ElogEditorFrame frame, long revision, String source) {
        if (!active) return;
        Display display = app.getDisplay();
        int context = contextRevision;
        long request = frame.analysisRequest;
        Path path = frame.filePath;
        client.analyze(frame.engineVersion(), path, frame.assistanceProjectId(), source, diagnosticsLevel(),
                dirtyBuffers(frame)).whenComplete((analysis, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active || frame.isDisposed() || frame.revision != revision || frame.analysisRequest != request
                        || context != contextRevision || !Objects.equals(path, frame.filePath)) return;
                if (failure != null) {
                    noteFailure(failure);
                    frame.analysisFailed(client.describe(failure));
                } else {
                    frame.applyAnalysis(analysis);
                }
            });
        });
    }

    void requestAssistance(ElogEditorFrame frame, String kind, int offset, int requestId, int version) {
        if (!active) return;
        if (!serverReachable) {
            frame.receiveAssistance(requestId, version, AssistResult.empty(kind, offset, serverError));
            return;
        }
        if (engines.isEmpty()) {
            // The host answers 503 to every assist while no engine is registered: answer here, without a call or a log line.
            frame.receiveAssistance(requestId, version, AssistResult.empty(kind, offset, NO_ENGINE));
            return;
        }
        long revision = frame.revision;
        Path path = frame.filePath;
        String preferred = frame.assistanceProjectId();
        int configuration = contextRevision;
        Display display = app.getDisplay();
        client.assist(frame.engineVersion(), path, frame.sourceText(), kind, offset, preferred, dirtyBuffers(frame)).whenComplete((result, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active || frame.isDisposed() || frame.revision != revision || configuration != contextRevision
                        || !Objects.equals(path, frame.filePath)) return;
                if (failure != null) {
                    noteFailure(failure);
                    log.debug("Elog assistance failed for {}: {}", path, client.describe(failure));
                    frame.receiveAssistance(requestId, version,
                            AssistResult.empty(kind, offset, "Assistance failed: " + client.describe(failure)));
                } else {
                    frame.receiveAssistance(requestId, version, result);
                }
            });
        });
    }

    /** Unsaved texts of the other open documents, so resolution across files sees what was typed. */
    private Map<Path, String> dirtyBuffers(ElogEditorFrame except) {
        Map<Path, String> buffers = new LinkedHashMap<>();
        for (ElogEditorFrame editor : editorFrames()) {
            if (editor != except && editor.filePath != null && editor.isDirty()) buffers.put(editor.filePath, editor.sourceText());
        }
        return Map.copyOf(buffers);
    }

    /** Verify one editor document as typed; the report or the error arrives on the SWT thread. */
    void checkDocument(ElogEditorFrame frame, Consumer<CheckReport> onReport, Consumer<String> onError) {
        if (!active) return;
        if (frame.filePath == null) {
            onError.accept("Save the document first; ElogIdeWeb checks documents by path.");
            return;
        }
        deliver(client.checkDocument(frame.filePath, frame.sourceText(), frame.assistanceProjectId(), dirtyBuffers(frame)),
                onReport, onError);
    }

    /** Verify every file of a project with its own engine; the report or the error arrives on the SWT thread. */
    void checkProject(Project project, boolean includeSyslib, Consumer<CheckReport> onReport, Consumer<String> onError) {
        if (!active) return;
        deliver(client.checkProject(project.id(), includeSyslib, "", dirtyBuffers(null)), onReport, onError);
    }

    private void deliver(java.util.concurrent.CompletableFuture<CheckReport> call, Consumer<CheckReport> onReport,
                         Consumer<String> onError) {
        Display display = app.getDisplay();
        call.whenComplete((report, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active) return;
                if (failure != null) {
                    noteFailure(failure);
                    onError.accept("Check failed: " + client.describe(failure));
                } else {
                    onReport.accept(report);
                }
            });
        });
    }

    // =========================================================================
    // Run and debug (elog_ide docs/plato_debugger_plan.md)
    // =========================================================================

    /** Run the document's reasoning as typed; the report is shown in the debug frame. */
    void runDocument(ElogEditorFrame frame) {
        if (!active) return;
        app.showAndActivateFrame(debugFrame);
        if (frame.filePath == null) {
            debugFrame.showError("Save the document first; ElogIdeWeb runs documents by path.");
            return;
        }
        debugFrame.runStarted(frame.filePath, projectName(frame.assistanceProjectId()), runScopeText());
        deliverJson(client.run(frame.filePath, frame.sourceText(), frame.assistanceProjectId(), dirtyBuffers(frame), debugFrame.runSettings()),
                debugFrame::showRunReport, debugFrame::showError, "Run");
    }

    /** Start a debugged run of the document as typed; the debug frame takes it from there. */
    void debugDocument(ElogEditorFrame frame) {
        if (!active) return;
        app.showAndActivateFrame(debugFrame);
        if (frame.filePath == null) {
            debugFrame.showError("Save the document first; ElogIdeWeb debugs documents by path.");
            return;
        }
        debugFrame.debugStarting(frame.filePath, frame.assistanceProjectId(), frame.getTitle(), projectName(frame.assistanceProjectId()), runScopeText());
        deliverJson(client.debugStart(frame.filePath, frame.sourceText(), frame.assistanceProjectId(), dirtyBuffers(frame), debugFrame.runSettings()),
                debugFrame::showDebugReport, debugFrame::showError, "Debug");
    }

    /** The name of a registered project, for a report's heading; empty when the id names none. */
    private String projectName(String projectId) {
        if (projectId == null || projectId.isEmpty()) return "";
        for (Project project : projects) if (project.id().equals(projectId)) return project.name();
        return "";
    }

    /** One command to the debugged run; the report or the error arrives on the SWT thread. */
    void debugCommand(String session, String command, Map<String, String> args, Consumer<JsonNode> onReport, Consumer<String> onError) {
        if (!active) return;
        deliverJson(client.debug(session, command, args), onReport, onError, "Debug");
    }

    /** Open the file of a step's rule and mark its row, so the reader sees the rule that acted; the mark leaves every other editor. */
    void showRuleRow(Path file, int line, String projectId) {
        if (file == null || line < 1) return;
        ElogEditorFrame target = openFile(file, projectId);
        for (ElogEditorFrame editor : editorFrames()) if (editor != target) editor.clearDebugRow();
        if (target != null) target.markDebugRow(line);
    }

    void clearDebugRows() {
        for (ElogEditorFrame editor : editorFrames()) editor.clearDebugRow();
    }

    void showDebugger() {
        app.showAndActivateFrame(debugFrame);
    }

    /** Restart from the debug frame: the document is opened (or found open) and debugged again as it is typed now. */
    void restartDebug(Path path, String projectId) {
        ElogEditorFrame frame = openFile(path, projectId);
        if (frame != null) debugDocument(frame);
    }

    /** A debugger command from an editor's toolbar, carried out by the debug frame, which is shown when it was hidden. */
    void debugAction(String action) {
        if (!active) return;
        if (debugFrame.getFrameState() == FrameState.STAGING) app.showAndActivateFrame(debugFrame);
        switch (action) {
            case "step" -> debugFrame.step();
            case "mine" -> debugFrame.stepToMine();
            case "end" -> debugFrame.toEnd();
            case "pause" -> debugFrame.pause();
            case "stop" -> debugFrame.stop();
            default -> log.warn("Unknown debug action {}", action);
        }
    }

    /** "Run until" from an editor: the debug frame is shown with the rule at the editor's caret line filled in, to confirm with Enter. */
    void debugUntilRule(ElogEditorFrame frame, int line) {
        if (!active) return;
        app.showAndActivateFrame(debugFrame);
        String file = frame.filePath == null ? "" : frame.filePath.getFileName().toString();
        debugFrame.prepareUntil("rule", file + ":" + line);
    }

    /** The debug frame reports its state; every editor's run and debug buttons follow it. */
    void debugStateChanged(boolean live, boolean busy, boolean session) {
        for (ElogEditorFrame editor : editorFrames()) editor.updateDebugButtons(live, busy, session);
    }

    /** A new editor's run and debug buttons start from the debug frame's present state. */
    void applyDebugState(ElogEditorFrame editor) {
        if (debugFrame == null) editor.updateDebugButtons(false, false, false);
        else debugFrame.applyStateTo(editor);
    }

    // ---- the debug frame's saved settings ----

    // The setters save only once the settings are loaded: the debug frame is built, and may report a resize, before initSubapp.

    boolean debugFollowRule() { return debugFollowRule; }

    void setDebugFollowRule(boolean value) {
        if (!active || value == debugFollowRule) return;
        debugFollowRule = value;
        saveCfg(settingsPath());
    }

    boolean debugNeeds() { return debugNeeds; }

    void setDebugNeeds(boolean value) {
        if (!active || value == debugNeeds) return;
        debugNeeds = value;
        saveCfg(settingsPath());
        // The checkbox is on every editor's toolbar and on the debug frame's: all of them show the choice.
        for (ElogEditorFrame editor : editorFrames()) editor.showQuestionsAsNeeds(value);
        debugFrame.showQuestionsAsNeeds(value);
    }

    /**
     * The run scopes, in the order the editors' combobox lists them: alone (this file only), file (this file and the
     * syslib) and project (every file of its project and the syslib). The values are the run setting {@code scope};
     * project is the engines' default and is sent as no setting.
     */
    static final java.util.List<String> SCOPES = java.util.List.of("alone", "file", "project");

    /** The run setting scope sent with Run and Debug: alone, file or project; an unknown saved value is file. */
    String runScope() { return SCOPES.contains(runScope) ? runScope : "file"; }

    /** Chosen on one editor's toolbar: saved, and every other editor's choice follows. */
    void setRunScope(String value) {
        if (!active || value.equals(runScope())) return;
        runScope = value;
        saveCfg(settingsPath());
        for (ElogEditorFrame editor : editorFrames()) editor.showRunScope(runScope());
    }

    /** How the scope reads in a status or a report header. */
    String runScopeText() {
        switch (runScope()) {
            case "alone": return "this file only";
            case "project": return "whole project";
            default: return "this file + syslib";
        }
    }

    boolean debugGroupByValue() { return debugGroupByValue; }

    void setDebugGroupByValue(boolean value) {
        if (!active || value == debugGroupByValue) return;
        debugGroupByValue = value;
        saveCfg(settingsPath());
    }

    int[] debugSashWeights() {
        try {
            String[] parts = (debugSash == null ? "" : debugSash).split(",");
            int left = Integer.parseInt(parts[0].strip());
            int right = Integer.parseInt(parts[1].strip());
            if (left > 0 && right > 0) return new int[]{left, right};
        } catch (RuntimeException ignored) {
            // an unreadable setting falls back to the default
        }
        return new int[]{40, 60};
    }

    void setDebugSashWeights(int[] weights) {
        if (!active || weights.length != 2 || weights[0] <= 0 || weights[1] <= 0) return;
        String value = weights[0] + "," + weights[1];
        if (value.equals(debugSash)) return;
        debugSash = value;
        saveCfg(settingsPath());
    }

    private void deliverJson(java.util.concurrent.CompletableFuture<JsonNode> call, Consumer<JsonNode> onReport, Consumer<String> onError, String what) {
        Display display = app.getDisplay();
        call.whenComplete((report, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active) return;
                if (failure != null) {
                    noteFailure(failure);
                    onError.accept(what + " failed: " + client.describe(failure));
                } else {
                    onReport.accept(report);
                }
            });
        });
    }

    /** Ask the service to re-read every project file. */
    void reindexProjects() {
        if (!active) return;
        Display display = app.getDisplay();
        client.reindex().whenComplete((result, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active) return;
                if (failure != null) {
                    noteFailure(failure);
                    showError("Cannot reindex", client.describe(failure));
                } else {
                    log.info("ElogIdeWeb reindexed");
                    refreshStatus();
                }
            });
        });
    }

    /** Ask the service to rebuild its grammar; the poll re-analyzes the editors when the revision moved. */
    public void reloadGrammar() {
        if (!active) return;
        Display display = app.getDisplay();
        client.reloadGrammar().whenComplete((result, failure) -> {
            if (display.isDisposed()) return;
            display.asyncExec(() -> {
                if (!active) return;
                if (failure != null) {
                    noteFailure(failure);
                    showError("Cannot reload the grammar", client.describe(failure));
                } else {
                    log.info("ElogIdeWeb grammar reload: {}", result.path("grammarStatus").asText("").split("\n", 2)[0]);
                    refreshStatus();
                }
            });
        });
    }

    // =========================================================================
    // Projects: this application owns the file, ElogIdeWeb reads it
    // =========================================================================

    private Path projectsPath() {
        if (projectsFileLocation == ProjectsFileLocation.CUSTOM && projectsFile != null && !projectsFile.toString().isBlank()) {
            return app.getWorkingDirectory().resolve(projectsFile).normalize();
        }
        return cloudProjectsPath();
    }

    /** ElogProjects.json in the application's cloud storage directory, the default location. */
    private Path cloudProjectsPath() {
        return Path.of(app.getCloudStoragePath()).resolve("ElogProjects.json");
    }

    private void loadProjects() {
        try {
            projects = ElogProjectRegistry.read(projectsPath());
            projectConfigError = "";
            log.info("Loaded {} Elog projects from {}", projects.size(), projectsPath());
        } catch (IOException | RuntimeException ex) {
            projectConfigError = "Cannot load Elog projects: " + ex.getMessage();
            log.error(projectConfigError, ex);
        }
    }

    void saveProjects(List<Project> replacement) throws IOException {
        if (!projectConfigError.isEmpty()) throw new IOException(projectConfigError);
        ElogProjectRegistry.write(projectsPath(), replacement);
        projects = List.copyOf(replacement);
        contextRevision++;
        log.info("Elog projects written to {} ({} projects); ElogIdeWeb picks the file up on its next poll",
                projectsPath(), projects.size());
        for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
        for (ElogCheckFrame frame : List.copyOf(checkFrames.values())) frame.projectsChanged();
        projectsFrame.refresh();
    }

    /** Store {@code project}, replacing the registration with the same id or adding it; false when refused. */
    boolean saveProject(Project project) {
        List<Project> replacement = new ArrayList<>();
        boolean replaced = false;
        for (Project existing : projects) {
            if (existing.id().equals(project.id())) {
                replacement.add(project);
                replaced = true;
            } else replacement.add(existing);
        }
        if (!replaced) replacement.add(project);
        try {
            saveProjects(replacement);
            return true;
        } catch (IOException | RuntimeException ex) {
            log.error("Cannot apply Elog project properties for {} in {}", project.id(), projectsPath(), ex);
            showError("Cannot save Elog project", ex.getMessage() == null ? ex.toString() : ex.getMessage());
            projectsFrame.refresh();
            return false;
        }
    }

    ElogProjectsFrame showProjects() {
        projectsFrame.refresh();
        app.showAndActivateFrame(projectsFrame);
        return projectsFrame;
    }

    /** Show the project's check frame, creating it on first use. */
    ElogCheckFrame openCheck(Project project) {
        ElogCheckFrame frame = checkFrames.get(project.id());
        if (frame == null || frame.isDisposed()) {
            frame = new ElogCheckFrame(this, project.id());
            frame.createContent();
            checkFrames.put(project.id(), frame);
            app.route(frame, frame.getDefaultPanel());
        }
        app.showAndActivateFrame(frame);
        return frame;
    }

    // =========================================================================
    // Documents
    // =========================================================================

    public ElogEditorFrame createNew() {
        return createFrame(null, ElogFile.empty());
    }

    /** Whether the subapp is running; other subapps (TinyMCE code blocks) ask before using the language client. */
    public boolean isServiceActive() { return active; }

    /** The projects tree reports its expanded rows; they are saved at once so a crash loses nothing. */
    void projectsTreeExpansionChanged(String keys) {
        if (!active || keys.equals(projectsTreeExpanded)) return;
        projectsTreeExpanded = keys;
        saveCfg(settingsPath());
    }

    /** Analysis of a text that is no document here, by {@code version} ("" for the service's default, or latest), with the live diagnostics level. */
    public java.util.concurrent.CompletableFuture<Analysis> analyzeText(String version, String text) {
        return client.analyze(version, null, "", text, diagnosticsLevel(), Map.of());
    }

    /** Whether the last poll reached ElogIdeWeb; while it did not, a caller should not send requests but wait for {@link #addContextListener}. */
    public boolean isServerReachable() { return serverReachable; }

    /** Run on the SWT thread whenever the service becomes reachable or its grammar or projects change: re-request every analysis then. */
    public void addContextListener(Runnable listener) { contextListeners.add(listener); }

    public void removeContextListener(Runnable listener) { contextListeners.remove(listener); }

    /** The analyze request's diagnostics level for the current setting: off asks for syntax only. */
    private String diagnosticsLevel() {
        return switch (liveDiagnostics()) {
            case "keywords" -> "keywords";
            case "names" -> "names";
            default -> "syntax";
        };
    }

    /** {@code off}, {@code keywords} or {@code names}; anything unknown reads as names. */
    String liveDiagnostics() {
        String level = liveDiagnostics == null ? "" : liveDiagnostics.strip().toLowerCase();
        return level.equals("off") || level.equals("keywords") ? level : "names";
    }

    /** From the editor context menu: save the level and re-analyze every open document with it. */
    void setLiveDiagnostics(String level) {
        if (level.equals(liveDiagnostics())) return;
        liveDiagnostics = level;
        saveCfg(settingsPath());
        for (ElogEditorFrame frame : editorFrames()) frame.requestAnalysis();
        log.debug("ElogEditor live diagnostics: {}", level);
    }

    /**
     * Open {@code text} in a tab that saves through {@code writeBack} instead of a file, as TinyMCE
     * does for an Elog code block; assistance uses {@code engineVersion}. Save as writes a file and
     * unlinks the tab.
     */
    public ElogEditorFrame openLinked(String title, String text, String engineVersion, Consumer<String> writeBack) {
        ElogEditorFrame frame = new ElogEditorFrame(this, null, ElogFile.empty());
        frame.link(title, engineVersion, text, writeBack);
        frame.createContent();
        app.route(frame, frame.getDefaultPanel());
        app.showAndActivateFrame(frame);
        frame.focusEditor();
        return frame;
    }

    private ElogEditorFrame createFrame(Path path, ElogFile.Contents contents) {
        ElogEditorFrame frame = new ElogEditorFrame(this, path, contents);
        frame.createContent();
        if (path != null) openFiles.put(path, frame);
        app.route(frame, frame.getDefaultPanel());
        app.showAndActivateFrame(frame);
        frame.focusEditor();
        return frame;
    }

    /** Open {@code path} with the context of {@code projectId}, for files shared between projects. */
    public ElogEditorFrame openFile(Path path, String projectId) {
        ElogEditorFrame frame = openFile(path);
        if (frame != null) frame.setAssistanceProjectId(projectId);
        return frame;
    }

    public ElogEditorFrame openFile(Path path) {
        try {
            Path canonical = ElogFile.canonicalPath(path);
            ElogEditorFrame existing = openFiles.get(canonical);
            if (existing != null) {
                app.showAndActivateFrame(existing);
                existing.focusEditor();
                return existing;
            }
            ElogFile.Contents contents = ElogFile.read(canonical);
            rememberDirectory(canonical.getParent());
            return createFrame(canonical, contents);
        } catch (IOException ex) {
            log.error("Cannot open Elog file {}", path, ex);
            showError("Cannot open file", path + "\n\n" + ex.getMessage());
            return null;
        }
    }

    public void openDialog() {
        FileDialog dialog = new FileDialog(app.getShell(), SWT.OPEN);
        dialog.setText("Open in ElogEditor");
        dialog.setFilterExtensions(new String[]{"*.elog", "*.*"});
        dialog.setFilterNames(new String[]{"Elog documents (*.elog)", "All files"});
        if (!lastDirectory.isEmpty()) dialog.setFilterPath(lastDirectory);
        String path = dialog.open();
        if (path != null) openFile(Path.of(path));
    }

    /** What an open request found: the canonical path, whether the tab already existed, and the buffer's line count. */
    record OpenResult(Path path, boolean alreadyOpen, int lineCount) {}

    /**
     * Open {@code path}, with {@code projectId} context when given, and place the caret at the 1-based
     * line and column (line 0 keeps the current position). Used by the check-report links; null when
     * the file cannot be read, which openFile has already reported.
     */
    OpenResult openAt(Path path, int line, int column, String projectId) {
        Path canonical;
        try {
            canonical = ElogFile.canonicalPath(path);
        } catch (IOException ex) {
            log.error("Cannot resolve Elog file {}", path, ex);
            return null;
        }
        boolean alreadyOpen = openFiles.containsKey(canonical);
        ElogEditorFrame frame = projectId == null ? openFile(canonical) : openFile(canonical, projectId);
        if (frame == null) return null;
        if (line > 0) frame.goTo(line, column);
        return new OpenResult(canonical, alreadyOpen, frame.lineCount());
    }

    private boolean openFromBrowser(Path path, Integer line) {
        if (!isElogFile(path) || !Files.isRegularFile(path)) return false;
        ElogEditorFrame frame = openFile(path);
        if (frame == null) return true; // openFile has already reported the read failure.
        if (line > 0) frame.goToLine(line);
        return true;
    }

    public static boolean isElogFile(Path path) {
        return path != null && path.getFileName() != null
                && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".elog");
    }

    /** FileBrowser2 context menu: create a new Elog document in the browsed directory and open it. */
    private void addNewFileMenuItem(Menu menu, Path selectedPath) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText("New Elog Editor file...");
        item.addListener(SWT.Selection, e -> createNewFileInBrowser());
    }

    private void createNewFileInBrowser() {
        FileBrowser2Frame fb = app.getdefaultSubapp().getFileBrowserFrame();
        File dir = fb.getCurrentDirectory();
        if (dir == null) {
            log.debug("New Elog file: FileBrowser2 has no current directory");
            return;
        }

        String name = fb.promptForName("New Elog Editor file", "Enter file name:", "New Document.elog");
        if (name == null || name.trim().isEmpty()) return;
        name = name.trim();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".elog")) name += ".elog";

        Path path = dir.toPath().resolve(name).toAbsolutePath().normalize();
        if (Files.exists(path)) {
            MessageBox msg = new MessageBox(app.getShell(), SWT.ICON_WARNING | SWT.OK);
            msg.setText("File Exists");
            msg.setMessage("A file or folder with that name already exists.");
            msg.open();
            return;
        }

        try {
            // Same bytes the editor writes for an empty buffer: UTF-8, no BOM, nothing else.
            ElogFile.write(path, "", ElogFile.empty());
            log.info("Created Elog document: {}", path);
        } catch (IOException ex) {
            log.error("Failed to create Elog document: {}", path, ex);
            showError("Cannot create file", path + "\n\n" + ex.getMessage());
            return;
        }

        fb.navigateTo(dir, path.toFile());
        openFile(path);
    }

    void rememberDirectory(Path directory) {
        lastDirectory = directory.toString();
        saveCfg(settingsPath());
    }

    ElogEditorFrame findOpen(Path path) { return openFiles.get(path); }

    /** Where the editor resources were found, kept because every resource request asks for them again. */
    private Path editorResourcesFound;

    /**
     * Editor web resources (editor.html and friends). The configured directory is relative to the
     * working directory; when it holds no editor.html, japp's own copy beside this application's
     * project is used, so applications in sibling projects need no setting. The directory is settled
     * in initSubapp and the files do not move while the application runs, so it is looked up once.
     */
    Path editorResources() {
        if (editorResourcesFound == null) editorResourcesFound = findEditorResources();
        return editorResourcesFound;
    }

    private Path findEditorResources() {
        Path configured = app.getWorkingDirectory().resolve(editorResourceDirectory).normalize();
        if (Files.exists(configured.resolve("editor.html"))) return configured;
        Path fallback = app.getWorkingDirectory().resolve("../japp/data/elog_editor").normalize();
        if (Files.exists(fallback.resolve("editor.html"))) {
            log.debug("ElogEditor resources not in {}; using {}", configured, fallback);
            return fallback;
        }
        log.warn("ElogEditor resources not found in {} or {}", configured, fallback);
        return configured;
    }

    void pathChanged(ElogEditorFrame frame, Path oldPath, Path newPath) {
        if (oldPath != null) openFiles.remove(oldPath);
        openFiles.put(newPath, frame);
        rememberDirectory(newPath.getParent());
    }

    /** Save every document that has something to save; one that fails or is cancelled does not stop the others. */
    public void saveAll() {
        for (ElogEditorFrame frame : editorFrames()) {
            if (frame.needsSave()) frame.saveDocument();
        }
    }

    boolean anyNeedsSave() {
        for (ElogEditorFrame frame : editorFrames()) if (frame.needsSave()) return true;
        return false;
    }

    List<ElogEditorFrame> editorFrames() {
        List<ElogEditorFrame> editors = new ArrayList<>();
        for (ContentFrame frame : frames) {
            if (frame instanceof ElogEditorFrame editor && !editor.isDisposed()) editors.add(editor);
        }
        return editors;
    }

    // =========================================================================
    // Back and Forward
    // =========================================================================

    /** An editor reports its caret (on every move and when it gains focus); untitled documents have no place. */
    void noteCaret(ElogEditorFrame frame) {
        if (frame.filePath == null) return;
        if (navigation.note(frame.filePath, frame.caretOffset, frame.caretLine)) refreshNavigation();
    }

    boolean canNavigateBack() { return navigation.canBack(); }

    boolean canNavigateForward() { return navigation.canForward(); }

    void navigateBack() { navigateTo(navigation.back()); }

    void navigateForward() { navigateTo(navigation.forward()); }

    /** Open the place's file when it was closed, put the caret there, and let every editor's buttons follow. */
    private void navigateTo(ElogNavigationHistory.Place place) {
        if (place == null) return;
        ElogEditorFrame frame = openFile(place.file());
        if (frame != null) frame.revealOffset(place.offset());
        refreshNavigation();
    }

    private void refreshNavigation() {
        for (ElogEditorFrame editor : editorFrames()) editor.refreshNavigationButtons();
    }

    @Override
    public ContentFrame getOrCreateFrame(String className, ObjectNode suffix) {
        if (className.equals(ElogProjectsFrame.class.getName())) return super.getOrCreateFrame(className, suffix);
        if (className.equals(ElogDebugFrame.class.getName())) return super.getOrCreateFrame(className, suffix);
        if (className.equals(ElogCheckFrame.class.getName())) {
            String id = suffix == null ? "" : suffix.path("projectId").asText("");
            for (Project project : projects) {
                if (project.id().equals(id)) return openCheck(project);
            }
            return null;
        }
        if (!className.equals(ElogEditorFrame.class.getName()) || suffix == null
                || !suffix.hasNonNull("filePath")) return null;
        ElogEditorFrame frame = openFile(Path.of(suffix.get("filePath").asText()));
        if (frame != null) frame.restorePosition(suffix.path("caretOffset").asInt(),
                suffix.path("topLine").asInt());
        return frame;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        frames.remove(frame);
        openFiles.values().remove(frame);
        checkFrames.values().remove(frame);
    }

    // =========================================================================
    // MCP guided reading
    // =========================================================================

    /** Guided-reading tools for the chat session a hosting subapp (HeadlessRider, Codex UI) has just created. */
    @Override
    public void registerMcpTools(McpContext context, SandboxRegistry registry, String sessionId) {
        ElogHighlightRowTool.register(context, registry, app, sessionId);
    }

    List<McpSessionProvider.Session> collaborationSessions() {
        List<McpSessionProvider.Session> sessions = new ArrayList<>();
        for (McpSessionProvider provider : app.findSubapps(McpSessionProvider.class)) {
            sessions.addAll(provider.listMcpSessions());
        }
        sessions.sort(Comparator.comparing(McpSessionProvider.Session::label)
                .thenComparing(McpSessionProvider.Session::id));
        return sessions;
    }

    /** Read-only snapshot of open editors assigned to a live caller. Called on the SWT thread. */
    List<ElogEditorFrame> guidedReadingEditors(String sessionId) {
        if (!active || sessionId == null) return List.of();
        boolean sessionOpen = false;
        for (McpSessionProvider.Session session : collaborationSessions()) {
            if (session.id().equals(sessionId)) {
                sessionOpen = true;
                break;
            }
        }
        if (!sessionOpen) return List.of();
        List<ElogEditorFrame> eligible = new ArrayList<>();
        for (ElogEditorFrame frame : openFiles.values()) {
            if (frame.allowsGuidedReading(sessionId)) eligible.add(frame);
        }
        return List.copyOf(eligible);
    }

    /** Snapshot captured after applying a highlight; clearing it produces a null rowText. */
    public record HighlightResult(int lineCount, String rowText) {}

    /** Called on the SWT thread by the session-bound MCP tool. */
    public HighlightResult highlightRow(Path path, String sessionId, Integer row, boolean reveal) throws IOException {
        ElogEditorFrame frame = findOpen(ElogFile.canonicalPath(path));
        if (frame == null || frame.isDisposed()) {
            throw new IllegalStateException("File is not open in ElogEditor: " + path);
        }
        return frame.highlightRow(sessionId, row, reveal);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    void showError(String title, String message) {
        MessageBox dialog = new MessageBox(app.getShell(), SWT.ICON_ERROR | SWT.OK);
        dialog.setText(title);
        dialog.setMessage(message);
        dialog.open();
    }

    @Override
    public void stopSubapp() {
        // A debugged run left in the service would wait there for a command that never comes.
        if (!debugFrame.isDisposed()) debugFrame.stop();
        active = false;
        app.getDisplay().timerExec(-1, pollTimer);
        app.getdefaultSubapp().getFileBrowserFrame().removeFileOpenHandler(fileOpenHandler);
        app.getdefaultSubapp().getFileBrowserFrame().removeContextMenuExtender(contextMenuExtender);
        for (ContentFrame frame : new ArrayList<>(frames)) frame.close();
        openFiles.clear();
        for (MenuItem item : menuItems) item.dispose();
        menuItems.clear();
        if (toolbarButton != null && !toolbarButton.isDisposed()) toolbarButton.dispose();
        app.getToolbar().layout(true);
        saveCfg(settingsPath());
        log.info("ElogEditor stopped");
    }
}
