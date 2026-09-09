package com.sodol.japp.subapps.elog_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogGrammar;
import com.sodol.japp.elog.ElogAssistance;
import com.sodol.japp.elog.ElogProjectIndex;
import com.sodol.japp.elog.ElogSymbols;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BiPredicate;

public class ElogEditorSubapp extends Subapp implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @DS_ORM protected String lexerGrammarFile = "";
    @DS_ORM protected String parserGrammarFile = "";
    /** Read only to migrate settings written before separate grammar file paths. */
    @DS_ORM @DS_No_UI_Gen private String grammarDirectory = "";
    @DS_ORM protected boolean autoReloadGrammar = true;
    @DS_ORM protected int tabWidth = 4;
    /** Extra space between lines as a percentage of the font's line height. */
    @DS_ORM protected int lineSpacingPercent = 25;
    /** Pause after the last edit before the source is re-analyzed and recolored. */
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
    /** Directory holding editor.html, editor_bridge.js and the CodeMirror files. */
    @DS_ORM protected String editorResourceDirectory = "data/elog_editor";

    private final Map<Path, ElogEditorFrame> openFiles = new LinkedHashMap<>();
    private final List<MenuItem> menuItems = new ArrayList<>();
    private final BiPredicate<Path, Integer> fileOpenHandler = this::openFromBrowser;
    private final Runnable pollTimer = this::poll;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(this::createWorker);
    private ToolbarButton toolbarButton;
    private ElogGrammar grammar;
    private ElogGrammar.Sources lastAttempt;
    private boolean reloadPending;
    private boolean active;
    private String grammarStatus = "Loading grammar";
    private volatile String lastReloadError = "";
    private List<ElogProjectIndex.Project> projects = List.of();
    private final ElogProjectIndex projectIndex = new ElogProjectIndex();
    private ElogProjectIndex.Snapshot projectSnapshot = ElogProjectIndex.Snapshot.empty();
    private ElogProjectsFrame projectsFrame;
    private boolean indexPending;
    private boolean reindexRequested;
    private int projectRevision;
    private String projectConfigError = "";
    private String indexError = "";
    private final Map<ElogEditorFrame, AssistanceTask> assistanceTasks = new HashMap<>();

    public ElogEditorSubapp(App app) {
        super(app);
        editorFont.fromFontData(app.getDefaultMonospacedFontDataCfg().toFontData());
    }

    private Thread createWorker(Runnable task) {
        Thread thread = new Thread(task, "ElogEditor");
        thread.setDaemon(true);
        return thread;
    }

    @Override
    public void initSubapp() {
        loadCfg(settingsPath());
        migrateGrammarFiles();
        try {
            projects = ElogProjectIndex.readProjects(projectsPath());
        } catch (IOException | RuntimeException ex) {
            projectConfigError = "Cannot load Elog projects: " + ex.getMessage();
            log.error(projectConfigError, ex);
        }
        tabWidth = Math.max(1, Math.min(tabWidth, 16));
        active = true;
        Menu newMenu = app.getMenu().getNewMenu();
        addMenuItem(newMenu, "ElogEditor document", this::createNew);
        addMenuItem(newMenu, "Elog projects", this::showProjects);
        addMenuItem(app.getMenu().getFileMenu(), "Open in ElogEditor...", this::openDialog);
        addMenuItem(app.getMenu().getFileMenu(), "Reload Elog grammar", this::reloadGrammar);
        toolbarButton = app.getToolbar().getSubappsSection().addButton("EL", "ElogEditor: new document", this::createNew);
        app.getdefaultSubapp().getFileBrowserFrame().addFileOpenHandler(fileOpenHandler);
        reloadGrammar();
        app.getDisplay().timerExec(2000, pollTimer);
        log.info("ElogEditor initialized");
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

    @Override
    public String getOptionsDlgTabName() { return "ElogEditor"; }

    @Override
    public String getMenuLabel() { return "ElogEditor"; }

    @Override
    public boolean canCreateNew() { return true; }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        super.onOptionsDlgApply(cfgUI);
        tabWidth = Math.max(1, Math.min(tabWidth, 16));
        saveCfg(settingsPath());
        onAppConfigChanged();
        reloadGrammar();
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

    public ElogEditorFrame createNew() {
        return createFrame(null, ElogFile.empty());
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

    private boolean openFromBrowser(Path path, Integer line) {
        if (!isElogFile(path) || !java.nio.file.Files.isRegularFile(path)) return false;
        ElogEditorFrame frame = openFile(path);
        if (frame == null) return true; // openFile has already reported the read failure.
        if (line > 0) frame.goToLine(line);
        return true;
    }

    public static boolean isElogFile(Path path) {
        return path != null && path.getFileName() != null
                && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".elog");
    }

    void rememberDirectory(Path directory) {
        lastDirectory = directory.toString();
        saveCfg(settingsPath());
    }

    ElogEditorFrame findOpen(Path path) { return openFiles.get(path); }

    /**
     * Editor web resources. The configured directory is relative to the working directory; when it
     * holds no editor.html, the sibling japp checkout is used so dependent projects work unconfigured.
     */
    Path editorResources() {
        Path configured = app.getWorkingDirectory().resolve(editorResourceDirectory).normalize();
        if (java.nio.file.Files.exists(configured.resolve("editor.html"))) return configured;
        Path sibling = app.getWorkingDirectory().toAbsolutePath().resolveSibling("japp")
                .resolve("data/elog_editor").normalize();
        if (java.nio.file.Files.exists(sibling.resolve("editor.html"))) return sibling;
        log.warn("ElogEditor resources not found in {} or {}", configured, sibling);
        return configured;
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

    void pathChanged(ElogEditorFrame frame, Path oldPath, Path newPath) {
        if (oldPath != null) openFiles.remove(oldPath);
        openFiles.put(newPath, frame);
        rememberDirectory(newPath.getParent());
    }

    public void saveAll() {
        for (ElogEditorFrame frame : editorFrames()) {
            if ((frame.isDirty() || frame.filePath == null) && !frame.saveDocument()) return;
        }
    }

    @Override
    public ContentFrame getOrCreateFrame(String className, ObjectNode suffix) {
        if (className.equals(ElogProjectsFrame.class.getName())) return showProjects();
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
        if (frame == projectsFrame) projectsFrame = null;
        if (frame instanceof ElogEditorFrame editor) cancelAssistance(editor);
        requestIndex(false);
    }

    String grammarStatus() { return grammarStatus; }

    public void reloadGrammar() { requestReload(true); }

    private void requestReload(boolean force) {
        if (!active || reloadPending) return;
        reloadPending = true;
        worker.submit(new ReloadTask(lexerGrammarFile, parserGrammarFile, force));
    }

    private void poll() {
        if (!active || app.getDisplay().isDisposed()) return;
        if (autoReloadGrammar) requestReload(false);
        for (ElogEditorFrame frame : editorFrames()) {
            frame.refreshSessions();
            if (frame.isMcpMode() || frame.getFrameState().isVisible()) frame.checkExternalChange();
        }
        requestIndex(false);
        app.getDisplay().timerExec(2000, pollTimer);
    }

    Future<?> analyze(ElogEditorFrame frame, long revision, String source) {
        if (grammar == null || !active) return null;
        return worker.submit(new AnalyzeTask(frame, revision, source, grammar));
    }

    private final class ReloadTask implements Runnable {
        private final String lexerFile;
        private final String parserFile;
        private final boolean force;
        private ElogGrammar loaded;
        private String error;

        ReloadTask(String lexerFile, String parserFile, boolean force) {
            this.lexerFile = lexerFile;
            this.parserFile = parserFile;
            this.force = force;
        }

        @Override
        public void run() {
            try {
                ElogGrammar.Sources sources = ElogGrammar.Sources.read(
                        app.getWorkingDirectory().resolve(lexerFile), app.getWorkingDirectory().resolve(parserFile));
                if (force || !sources.equals(lastAttempt)) {
                    lastAttempt = sources;
                    loaded = ElogGrammar.load(sources);
                }
            } catch (IOException | RuntimeException | StackOverflowError ex) {
                error = ex.getMessage();
                if (error == null) error = ex.getClass().getSimpleName();
                if (!error.equals(lastReloadError)) log.error("Elog grammar reload failed", ex);
            }
            if (!app.getDisplay().isDisposed()) app.getDisplay().asyncExec(this::apply);
        }

        private void apply() {
            reloadPending = false;
            if (!active) return;
            if (!lexerFile.equals(lexerGrammarFile) || !parserFile.equals(parserGrammarFile)) {
                requestReload(true);
                return;
            }
            if (loaded != null) {
                grammar = loaded;
                grammarStatus = "Grammar loaded";
                lastReloadError = "";
                for (ElogEditorFrame frame : editorFrames()) frame.requestAnalysis();
                requestIndex(true);
            } else if (error != null) {
                lastReloadError = error;
                grammarStatus = "Grammar reload failed; " + (grammar == null ? "highlighting unavailable" : "using previous grammar")
                        + "\n" + error;
            }
            for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
            if (projectsFrame != null) projectsFrame.refreshStatus();
        }
    }

    private final class AnalyzeTask implements Runnable {
        private final ElogEditorFrame frame;
        private final long revision;
        private final String source;
        private final ElogGrammar definition;
        private ElogGrammar.Analysis result;
        private String error;

        AnalyzeTask(ElogEditorFrame frame, long revision, String source, ElogGrammar definition) {
            this.frame = frame;
            this.revision = revision;
            this.source = source;
            this.definition = definition;
        }

        @Override
        public void run() {
            try {
                result = definition.analyze(source);
            } catch (RuntimeException | StackOverflowError ex) {
                log.error("Elog source analysis failed", ex);
                error = "Source analysis failed: " + ex.getClass().getSimpleName();
            }
            if (!app.getDisplay().isDisposed()) app.getDisplay().asyncExec(this::apply);
        }

        private void apply() {
            if (!active || frame.isDisposed() || frame.revision != revision || grammar != definition) return;
            frame.applyAnalysis(result, error);
        }
    }


    private void migrateGrammarFiles() {
        if (!lexerGrammarFile.isBlank() && !parserGrammarFile.isBlank()) return;
        Path directory = grammarDirectory.isBlank() ? editorResources().getParent().resolve("elog")
                : app.getWorkingDirectory().resolve(grammarDirectory).normalize();
        // Earlier defaults pointed at the parent of the current Omega grammar files.
        Path moved = directory.resolve("omega");
        if (!java.nio.file.Files.exists(directory.resolve("ElogLexer.g4"))
                && java.nio.file.Files.exists(moved.resolve("ElogLexer.g4"))
                && java.nio.file.Files.exists(moved.resolve("ElogParser.g4"))) directory = moved;
        if (lexerGrammarFile.isBlank()) lexerGrammarFile = directory.resolve("ElogLexer.g4").toString();
        if (parserGrammarFile.isBlank()) parserGrammarFile = directory.resolve("ElogParser.g4").toString();
        grammarDirectory = "";
        saveSubapp();
    }

    private Path projectsPath() { return app.getConfigDirectory().resolve("ElogProjects.json"); }

    List<ElogProjectIndex.Project> projects() { return projects; }

    List<ElogEditorFrame> editorFrames() {
        List<ElogEditorFrame> editors = new ArrayList<>();
        for (ContentFrame frame : frames) {
            if (frame instanceof ElogEditorFrame editor && !editor.isDisposed()) editors.add(editor);
        }
        return editors;
    }

    ElogProjectsFrame showProjects() {
        if (projectsFrame == null) {
            projectsFrame = new ElogProjectsFrame(this);
            projectsFrame.createContent();
            app.route(projectsFrame, projectsFrame.getDefaultPanel());
        }
        app.showAndActivateFrame(projectsFrame);
        return projectsFrame;
    }

    void saveProjects(List<ElogProjectIndex.Project> replacement) throws IOException {
        if (!projectConfigError.isEmpty()) throw new IOException(projectConfigError);
        ElogProjectIndex.writeProjects(projectsPath(), replacement);
        projects = List.copyOf(replacement);
        projectRevision++;
        requestIndex(true);
        for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
    }

    void setGrammarFiles(String lexer, String parser) throws IOException {
        Path lexerPath = app.getWorkingDirectory().resolve(lexer).toAbsolutePath().normalize();
        Path parserPath = app.getWorkingDirectory().resolve(parser).toAbsolutePath().normalize();
        if (!java.nio.file.Files.isRegularFile(lexerPath)) throw new IOException("Lexer grammar file is unavailable: " + lexerPath);
        if (!java.nio.file.Files.isRegularFile(parserPath)) throw new IOException("Parser grammar file is unavailable: " + parserPath);
        lexerGrammarFile = lexerPath.toString();
        parserGrammarFile = parserPath.toString();
        saveSubapp();
        reloadGrammar();
    }

    String projectStatus(ElogProjectIndex.Project project) {
        if (!projectConfigError.isEmpty()) return projectConfigError;
        if (!indexError.isEmpty()) return indexError;
        if (grammar == null) return "Waiting for grammar";
        ElogProjectIndex.Status status = projectSnapshot.statuses().get(project.id());
        return status == null ? "Indexing…" : status.summary() + (indexPending ? " (updating)" : "");
    }

    String projectErrors(ElogProjectIndex.Project project) {
        ElogProjectIndex.Status status = projectSnapshot.statuses().get(project.id());
        return status == null ? projectStatus(project) : String.join("\n", status.errors());
    }

    String projectStatus(Path file, String preferredId) {
        ElogProjectIndex.Project project = ElogProjectIndex.enclosingProject(projects, file);
        if (project == null) project = projectSnapshot.projectFor(file, preferredId);
        if (project == null) return "Standalone";
        return project.name() + " — " + projectStatus(project);
    }

    String projectConfigurationError() { return projectConfigError; }

    private Map<Path, String> openBuffers() {
        Map<Path, String> buffers = new LinkedHashMap<>();
        for (ElogEditorFrame editor : editorFrames()) {
            if (editor.filePath != null) buffers.put(editor.filePath, editor.sourceText());
        }
        return Map.copyOf(buffers);
    }

    void reindexProjects() { requestIndex(true); }

    private void requestIndex(boolean force) {
        reindexRequested |= force;
        if (!active || grammar == null || indexPending) return;
        indexPending = true;
        boolean rebuild = reindexRequested;
        reindexRequested = false;
        worker.submit(new IndexTask(projects, openBuffers(), grammar, projectRevision, rebuild));
    }

    private final class IndexTask implements Runnable {
        private final List<ElogProjectIndex.Project> definitions;
        private final Map<Path, String> buffers;
        private final ElogGrammar grammarDefinition;
        private final int revision;
        private final boolean force;
        private ElogProjectIndex.Snapshot result;
        private String error = "";

        IndexTask(List<ElogProjectIndex.Project> definitions, Map<Path, String> buffers,
                  ElogGrammar grammarDefinition, int revision, boolean force) {
            this.definitions = definitions;
            this.buffers = buffers;
            this.grammarDefinition = grammarDefinition;
            this.revision = revision;
            this.force = force;
        }

        @Override
        public void run() {
            try {
                result = projectIndex.scan(definitions, buffers, grammarDefinition, force);
            } catch (RuntimeException | StackOverflowError ex) {
                error = "Project indexing failed: " + ex.getMessage();
                log.error(error, ex);
            }
            if (!app.getDisplay().isDisposed()) app.getDisplay().asyncExec(this::apply);
        }

        private void apply() {
            indexPending = false;
            if (!active) return;
            if (revision == projectRevision && grammarDefinition == grammar) {
                indexError = error;
                if (result != null) projectSnapshot = result;
                for (ElogEditorFrame frame : editorFrames()) frame.updateStatus();
                if (projectsFrame != null) projectsFrame.refreshStatus();
            } else reindexRequested = true;
            if (reindexRequested) requestIndex(true);
        }
    }

    void requestAssistance(ElogEditorFrame frame, String kind, int offset, int requestId, int version) {
        if (!active) return;
        if (grammar == null) {
            frame.receiveAssistance(requestId, version, new ElogAssistance.Result(kind, offset, offset,
                    List.of(), "Configure lexer and parser grammar files in Elog projects."));
            return;
        }
        cancelAssistance(frame);
        AssistanceTask task = new AssistanceTask(frame, kind, offset, requestId, version);
        assistanceTasks.put(frame, task);
        worker.submit(task);
    }

    void cancelAssistance(ElogEditorFrame frame) {
        AssistanceTask task = assistanceTasks.remove(frame);
        if (task != null) task.cancel();
    }

    private final class AssistanceTask implements Runnable {
        private final ElogEditorFrame frame;
        private final String kind;
        private final int offset;
        private final int requestId;
        private final int version;
        private final long revision;
        private final int configurationRevision;
        private final String source;
        private final Path path;
        private final String preferredProject;
        private final ElogGrammar definition;
        private final List<ElogProjectIndex.Project> definitions;
        private final Map<Path, String> buffers;
        private ElogAssistance.Result result;
        private volatile boolean cancelled;
        private volatile ElogAssistance assistance;

        AssistanceTask(ElogEditorFrame frame, String kind, int offset, int requestId, int version) {
            this.frame = frame;
            this.kind = kind;
            this.offset = offset;
            this.requestId = requestId;
            this.version = version;
            this.revision = frame.revision;
            this.configurationRevision = projectRevision;
            this.source = frame.sourceText();
            this.path = frame.filePath;
            this.preferredProject = frame.assistanceProjectId();
            this.definition = grammar;
            this.definitions = projects;
            this.buffers = openBuffers();
        }

        void cancel() {
            cancelled = true;
            ElogAssistance running = assistance;
            if (running != null) running.cancel();
        }

        @Override
        public void run() {
            if (cancelled) return;
            try {
                ElogProjectIndex.Snapshot snapshot = projectIndex.snapshot(definitions, buffers, definition);
                ElogSymbols.Document current = path == null ? ElogProjectIndex.parse(null, source, definition)
                        : snapshot.documents().get(path);
                assistance = new ElogAssistance(snapshot.context(current, preferredProject));
                if (cancelled) return;
                result = assistance.query(current, kind, offset);
            } catch (RuntimeException | StackOverflowError ex) {
                log.error("Elog assistance failed for {}", path, ex);
                result = new ElogAssistance.Result(kind, offset, offset, List.of(), "Assistance failed: " + ex.getMessage());
            }
            if (!app.getDisplay().isDisposed()) app.getDisplay().asyncExec(this::apply);
        }

        private void apply() {
            if (assistanceTasks.get(frame) == this) assistanceTasks.remove(frame);
            if (cancelled || !active || frame.isDisposed() || frame.revision != revision || grammar != definition
                    || configurationRevision != projectRevision || !Objects.equals(path, frame.filePath)) return;
            frame.receiveAssistance(requestId, version, result);
        }
    }

    String contextProjectId(Path file, String preferredId) {
        ElogProjectIndex.Project project = projectSnapshot.projectFor(file, preferredId);
        return project == null ? "" : project.id();
    }

    void showError(String title, String message) {
        MessageBox dialog = new MessageBox(app.getShell(), SWT.ICON_ERROR | SWT.OK);
        dialog.setText(title);
        dialog.setMessage(message);
        dialog.open();
    }

    @Override
    public void stopSubapp() {
        active = false;
        app.getDisplay().timerExec(-1, pollTimer);
        app.getdefaultSubapp().getFileBrowserFrame().removeFileOpenHandler(fileOpenHandler);
        for (AssistanceTask task : assistanceTasks.values()) task.cancel();
        assistanceTasks.clear();
        worker.shutdownNow();
        for (ContentFrame frame : new ArrayList<>(frames)) frame.close();
        openFiles.clear();
        for (MenuItem item : menuItems) item.dispose();
        menuItems.clear();
        if (toolbarButton != null && !toolbarButton.isDisposed()) toolbarButton.dispose();
        app.getToolbar().layout(true);
        log.info("ElogEditor stopped");
    }
}
