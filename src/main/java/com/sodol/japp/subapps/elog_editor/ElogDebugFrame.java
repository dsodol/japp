package com.sodol.japp.subapps.elog_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.SWT;
import com.sodol.japp.core.DSCTabFolderRenderer;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/**
 * Run output and debugger for the Elog engines that reason step by step (elog_ide docs/plato_debugger_plan.md).
 * The run itself lives in ElogIdeWeb and waits there between commands; this frame sends the commands and shows what
 * comes back: the step the run stopped at (the rule, the values of its names, the facts it read, what it changed),
 * the steps before it, and the whole current state (every fact with the step and rule that stated it, grouped by
 * value on request, every relation record, the to-do list, the answers). There are no breakpoints: a command says
 * how far to go. A long command runs in slices; Pause gives it up where it stands.
 */
public final class ElogDebugFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final int PAGE = 1000;
    private static final int HISTORY = 300;
    private static final int SLICE_MS = 300;

    private SectionedBar3 toolbar;
    private Label statusLabel;
    private ToolbarButton stepButton;
    private ToolbarButton mineButton;
    private ToolbarButton endButton;
    private ToolbarButton pauseButton;
    private ToolbarButton restartButton;
    private ToolbarButton stopButton;
    private ToolbarButton untilButton;
    private Combo untilKind;
    private Text untilText;
    private Button followRule;
    private Button questionsAsNeeds;
    private SashForm sash;
    private StyledText stepText;
    private CTabFolder tabs;
    private CTabItem stepsTab;
    private CTabItem stateTab;
    private CTabItem runTab;
    private Table stepsTable;
    private Tree factsTree;
    private Table recordsTable;
    private org.eclipse.swt.widgets.List todoList;
    private Table answersTable;
    private org.eclipse.swt.widgets.List renderedList;
    private StyledText renderedText;
    private StyledText needsText;
    /** The files of the code the run executes, as the engine wrote them (README first); empty for an engine that writes none. */
    private final List<String> renderedFiles = new ArrayList<>();
    private StyledText runText;
    private Text filterText;
    private Button mineOnly;
    private Button changedOnly;
    private Button groupByValue;
    private Label pageLabel;
    private int offset;
    private Font monoFont;
    private Color changedColor;
    private Color mineColor;

    // ---- the debugged run ----
    private String session;
    private Path documentPath;
    private String projectId = "";
    private String documentTitle = "";
    private String status = "";
    /** A command is in flight. */
    private boolean busy;
    /** The request in flight asks for the full views; a slice of a long command asks for the counts only. */
    private boolean requestFull;
    private boolean pauseRequested;
    private JsonNode last;
    private final List<JsonNode> history = new ArrayList<>();
    /** The number of the step last shown with its rule in the editor. */
    private int shownStep = -1;

    public ElogDebugFrame(ElogEditorSubapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public ElogEditorSubapp getOwnerSubapp() { return (ElogEditorSubapp) super.getOwnerSubapp(); }

    @Override
    public String getTitle() { return "Elog run and debug"; }

    @Override
    public PanelName getDefaultPanel() { return PanelName.BOTTOM; }

    @Override
    public void createContent() {
        ElogEditorSubapp owner = getOwnerSubapp();
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        SectionedBar3.ToolbarSection commands = toolbar.getSectionLeft();
        stepButton = commands.addButton("Step", "Take the next step", this::step);
        mineButton = commands.addButton("Step to mine", "Run to the next step that touches the program itself, not the syslib", this::stepToMine);
        endButton = commands.addButton("To end", "Run to the end; Pause gives it up where it stands", this::toEnd);
        pauseButton = commands.addButton("Pause", "Pause a running command after its current slice", this::pause);
        restartButton = commands.addButton("Restart", "Debug the same document again from the start", this::restart);
        stopButton = commands.addButton("Stop", "End the debugged run", this::stop);
        SectionedBar3.ToolbarSection until = toolbar.getSectionCenter();
        untilKind = new Combo(until.getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        untilKind.setItems("relation", "value", "rule", "steps");
        untilKind.select(0);
        untilKind.setToolTipText("relation: a fact of it is stated (Next); value: a fact about it (x); rule: the rule at file:line acts; steps: this many steps");
        untilText = new Text(until.getComposite(), SWT.BORDER | SWT.SINGLE);
        untilText.setLayoutData(new RowData(180, SWT.DEFAULT));
        untilText.setMessage("Next  /  x  /  integer.elog:25  /  100");
        untilText.addListener(SWT.DefaultSelection, e -> runUntil());
        untilButton = until.addButton("Run until", "Run until the step named on the left", this::runUntil);
        SectionedBar3.ToolbarSection settings = toolbar.getSectionRight();
        questionsAsNeeds = new Button(settings.getComposite(), SWT.CHECK);
        questionsAsNeeds.setText("Questions as needs (extension)");
        questionsAsNeeds.setToolTipText("An extension on top of the Plato engine (run setting questions=need): the argument of each question is an "
                + "imperative need, which creates the records its result depends on and states nothing. Applies to Run and Debug.");
        questionsAsNeeds.setSelection(owner.debugNeeds());
        questionsAsNeeds.addListener(SWT.Selection, e -> owner.setDebugNeeds(questionsAsNeeds.getSelection()));
        followRule = new Button(settings.getComposite(), SWT.CHECK);
        followRule.setText("Show the rule in the editor");
        followRule.setSelection(owner.debugFollowRule());
        followRule.addListener(SWT.Selection, e -> owner.setDebugFollowRule(followRule.getSelection()));
        toolbar.enableWrapping();
        toolbar.requestLayout();

        statusLabel = new Label(this, SWT.NONE);
        GridData statusData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        statusData.horizontalIndent = 4;
        statusLabel.setLayoutData(statusData);
        statusLabel.setText("No debugged run: open a program and press Debug on the editor's toolbar.");

        monoFont = new Font(getDisplay(), owner.editorFont.toFontData());
        changedColor = new Color(getDisplay(), 255, 244, 190);
        mineColor = new Color(getDisplay(), 0, 60, 150);
        addListener(SWT.Dispose, e -> {
            monoFont.dispose();
            changedColor.dispose();
            mineColor.dispose();
        });

        sash = new SashForm(this, SWT.HORIZONTAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        stepText = new StyledText(sash, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        stepText.setFont(monoFont);
        stepText.setMargins(6, 4, 6, 4);
        // Same construction as the japp panels and ElogProjectFrame: default square CTabFolder look, the japp renderer, the toolbar font.
        tabs = new CTabFolder(sash, SWT.NONE);
        tabs.setRenderer(new DSCTabFolderRenderer(tabs));
        createStepsTab();
        createStateTab();
        createTodoTab();
        createAnswersTab();
        createNeedsTab();
        createRenderedTab();
        createRunTab();
        applyBarFont();
        tabs.setSelection(stepsTab);
        sash.setWeights(owner.debugSashWeights());
        stepText.addListener(SWT.Resize, e -> getDisplay().asyncExec(this::saveSash));
        updateButtons();
    }

    /** The application font changed: the toolbar, the controls on it and the tabs follow it, as in the other Elog frames. */
    @Override
    public void onAppConfigChanged() {
        if (toolbar == null || toolbar.isDisposed()) return;
        toolbar.updateFont(getApp().getAppFontDataCfg().toFontData());
        applyBarFont();
        layout(true, true);
    }

    private void applyBarFont() {
        for (Control control : new Control[]{untilKind, untilText, questionsAsNeeds, followRule}) {
            if (control != null && !control.isDisposed()) control.setFont(toolbar.getBarFont());
        }
        tabs.setFont(toolbar.getBarFont());
    }

    private void createStepsTab() {
        stepsTab = new CTabItem(tabs, SWT.NONE);
        stepsTab.setText("Steps");
        stepsTable = new Table(tabs, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        stepsTable.setHeaderVisible(true);
        stepsTable.setLinesVisible(true);
        column(stepsTable, "#", 60);
        column(stepsTable, "kind", 80);
        column(stepsTable, "rule", 260);
        column(stepsTable, "what it changed", 700);
        stepsTable.addListener(SWT.Selection, e -> {
            int index = stepsTable.getSelectionIndex();
            if (index >= 0 && index < history.size()) showStep(history.get(index), true);
        });
        stepsTab.setControl(stepsTable);
    }

    private void createStateTab() {
        stateTab = new CTabItem(tabs, SWT.NONE);
        stateTab.setText("State");
        Composite pane = new Composite(tabs, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        pane.setLayout(layout);

        Composite filters = new Composite(pane, SWT.NONE);
        filters.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        filters.setLayout(new GridLayout(8, false));
        new Label(filters, SWT.NONE).setText("Filter");
        filterText = new Text(filters, SWT.BORDER | SWT.SINGLE | SWT.SEARCH);
        filterText.setLayoutData(new GridData(220, SWT.DEFAULT));
        filterText.setMessage("text in the fact, Enter to apply");
        filterText.addListener(SWT.DefaultSelection, e -> { offset = 0; refreshState(); });
        mineOnly = check(filters, "Program only", "Only facts and records about the program's own values", () -> { offset = 0; refreshState(); });
        changedOnly = check(filters, "Changed by the last step", "Only what the last step changed", () -> { offset = 0; refreshState(); });
        groupByValue = check(filters, "Group by value", "The facts under each value they are about", () -> {
            getOwnerSubapp().setDebugGroupByValue(groupByValue.getSelection());
            if (last != null) fillFacts(last);
        });
        groupByValue.setSelection(getOwnerSubapp().debugGroupByValue());
        Button previous = new Button(filters, SWT.PUSH);
        previous.setText("◀");
        previous.setToolTipText("Previous " + PAGE);
        previous.addListener(SWT.Selection, e -> { if (offset > 0) { offset = Math.max(0, offset - PAGE); refreshState(); } });
        Button next = new Button(filters, SWT.PUSH);
        next.setText("▶");
        next.setToolTipText("Next " + PAGE);
        next.addListener(SWT.Selection, e -> {
            int total = last == null ? 0 : Math.max(last.path("factTotal").asInt(), last.path("recordTotal").asInt());
            if (offset + PAGE < total) { offset += PAGE; refreshState(); }
        });
        pageLabel = new Label(filters, SWT.NONE);
        pageLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        SashForm split = new SashForm(pane, SWT.VERTICAL);
        split.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        factsTree = new Tree(split, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        factsTree.setHeaderVisible(true);
        factsTree.setLinesVisible(true);
        treeColumn(factsTree, "fact", 460);
        treeColumn(factsTree, "is", 60);
        treeColumn(factsTree, "step", 60);
        treeColumn(factsTree, "stated by", 420);
        recordsTable = new Table(split, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        recordsTable.setHeaderVisible(true);
        recordsTable.setLinesVisible(true);
        column(recordsTable, "relation record", 460);
        column(recordsTable, "holds", 60);
        column(recordsTable, "result", 320);
        column(recordsTable, "step", 60);
        split.setWeights(65, 35);
        stateTab.setControl(pane);
    }

    private void createTodoTab() {
        CTabItem todoTab = new CTabItem(tabs, SWT.NONE);
        todoTab.setText("To do");
        todoList = new org.eclipse.swt.widgets.List(tabs, SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL);
        todoList.setFont(monoFont);
        todoTab.setControl(todoList);
    }

    private void createAnswersTab() {
        CTabItem answersTab = new CTabItem(tabs, SWT.NONE);
        answersTab.setText("Answers");
        answersTable = new Table(tabs, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        answersTable.setHeaderVisible(true);
        answersTable.setLinesVisible(true);
        column(answersTable, "query", 360);
        column(answersTable, "answer", 400);
        answersTab.setControl(answersTable);
    }

    /** The stack of needs and prerequisites, when the run treats its questions as needs (the Plato engine's extension). */
    private void createNeedsTab() {
        CTabItem needsTab = new CTabItem(tabs, SWT.NONE);
        needsTab.setText("Needs");
        needsText = new StyledText(tabs, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
        needsText.setFont(monoFont);
        needsText.setMargins(6, 4, 6, 4);
        needsText.setText("Questions are not taken as needs. Check \"Questions as needs (extension)\" and debug again.");
        needsTab.setControl(needsText);
    }

    private void fillNeeds(JsonNode report) {
        StringBuilder text = new StringBuilder();
        for (JsonNode line : report.path("needs")) text.append(line.asText()).append('\n');
        String shown = text.isEmpty() ? "Questions are not taken as needs. Check \"Questions as needs (extension)\" and debug again." : text.toString();
        if (!shown.equals(needsText.getText())) needsText.setText(shown);
    }

    /**
     * The code the run executes, when the engine writes it (the Plato engine's higher-order run): the files on the
     * left, the selected one on the right; Enter or a double click opens an .elog file in an editor.
     */
    private void createRenderedTab() {
        CTabItem renderedTab = new CTabItem(tabs, SWT.NONE);
        renderedTab.setText("Rendered");
        SashForm split = new SashForm(tabs, SWT.HORIZONTAL);
        renderedList = new org.eclipse.swt.widgets.List(split, SWT.SINGLE | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        renderedList.setToolTipText("The files the run executes, as the higher-order run wrote them; Enter or double click opens an .elog file");
        renderedText = new StyledText(split, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        renderedText.setFont(monoFont);
        renderedText.setMargins(6, 4, 6, 4);
        split.setWeights(22, 78);
        renderedList.addListener(SWT.Selection, e -> showRendered());
        renderedList.addListener(SWT.DefaultSelection, e -> {
            int index = renderedList.getSelectionIndex();
            if (index < 0 || !renderedFiles.get(index).endsWith(".elog")) return;
            getOwnerSubapp().showRuleRow(Path.of(renderedFiles.get(index)), 1, projectId);
        });
        renderedTab.setControl(split);
    }

    private void fillRendered(JsonNode report) {
        List<String> files = new ArrayList<>();
        for (JsonNode file : report.path("rendered")) files.add(file.asText());
        fillRenderedFiles(files);
    }

    /**
     * After a Run: the files the report names as rendered ("rendered C:\...\x.elog" in its induced lines), with the
     * README.md of their directory first, as a debugged run lists them.
     */
    private void fillRenderedFromRun(JsonNode report) {
        List<String> files = new ArrayList<>();
        for (JsonNode line : report.path("induced")) {
            String text = line.asText();
            if (text.startsWith("rendered ")) files.add(text.substring("rendered ".length()).strip());
        }
        if (!files.isEmpty()) {
            Path readme = Path.of(files.getFirst()).resolveSibling("README.md");
            if (java.nio.file.Files.isRegularFile(readme)) files.addFirst(readme.toString());
        }
        fillRenderedFiles(files);
    }

    private void fillRenderedFiles(List<String> files) {
        if (files.equals(renderedFiles)) return;
        renderedFiles.clear();
        renderedFiles.addAll(files);
        renderedList.removeAll();
        for (String file : files) renderedList.add(Path.of(file).getFileName().toString());
        renderedText.setText(files.isEmpty() ? "" : "The code the run executes is in " + Path.of(files.getFirst()).getParent()
                + ".\nSelect a file to read it here; Enter or a double click opens an .elog file in an editor.");
        if (!files.isEmpty()) {
            renderedList.setSelection(0);
            showRendered();
        }
    }

    private void showRendered() {
        int index = renderedList.getSelectionIndex();
        if (index < 0) return;
        Path file = Path.of(renderedFiles.get(index));
        try {
            renderedText.setText(java.nio.file.Files.readString(file));
        } catch (java.io.IOException | RuntimeException ex) {
            renderedText.setText("Cannot read " + file + ": " + ex.getMessage());
        }
    }

    private void createRunTab() {
        runTab = new CTabItem(tabs, SWT.NONE);
        runTab.setText("Run");
        runText = new StyledText(tabs, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
        runText.setFont(monoFont);
        runText.setMargins(6, 4, 6, 4);
        runTab.setControl(runText);
    }

    private static void column(Table table, String text, int width) {
        TableColumn column = new TableColumn(table, SWT.LEFT);
        column.setText(text);
        column.setWidth(width);
    }

    private static void treeColumn(Tree tree, String text, int width) {
        TreeColumn column = new TreeColumn(tree, SWT.LEFT);
        column.setText(text);
        column.setWidth(width);
    }

    private static Button check(Composite parent, String text, String tooltip, Runnable action) {
        Button button = new Button(parent, SWT.CHECK);
        button.setText(text);
        button.setToolTipText(tooltip);
        button.addListener(SWT.Selection, e -> action.run());
        return button;
    }

    private void saveSash() {
        if (isDisposed() || sash.isDisposed() || applying) return;
        getOwnerSubapp().setDebugSashWeights(sash.getWeights());
    }

    private boolean applying;

    /** "Questions as needs" chosen on an editor's toolbar. */
    void showQuestionsAsNeeds(boolean value) {
        if (questionsAsNeeds != null && !questionsAsNeeds.isDisposed()) questionsAsNeeds.setSelection(value);
    }

    /** The saved settings, once the subapp has loaded them (the frame is built before that). */
    void applySettings() {
        ElogEditorSubapp owner = getOwnerSubapp();
        applying = true;
        try {
            questionsAsNeeds.setSelection(owner.debugNeeds());
            followRule.setSelection(owner.debugFollowRule());
            groupByValue.setSelection(owner.debugGroupByValue());
            sash.setWeights(owner.debugSashWeights());
        } finally {
            applying = false;
        }
    }

    // =========================================================================
    // Commands
    // =========================================================================

    /**
     * The run settings for Run and Debug: scope=file when the editors' scope is "this file" (the Plato engine loads the
     * syslib and the document, not the rest of the project); questions=need when "Questions as needs" is checked here
     * (an extension of the Plato engine). A setting with the engine's default is left out, so other engines accept the
     * run with the scope "whole project".
     */
    Map<String, String> runSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        if (getOwnerSubapp().runScope().equals("file")) settings.put("scope", "file");
        if (questionsAsNeeds != null && !questionsAsNeeds.isDisposed() && questionsAsNeeds.getSelection()) settings.put("questions", "need");
        return settings;
    }

    void step() { command("step", Map.of()); }

    void stepToMine() { command("mine", Map.of()); }

    void toEnd() { command("end", Map.of()); }

    void runUntil() {
        String value = untilText.getText().strip();
        if (value.isEmpty()) {
            setStatus("Run until: name a relation, a value, a rule as file:line, or a number of steps.");
            untilText.setFocus();
            return;
        }
        command("until", Map.of(untilKind.getText(), value));
    }

    /** From an editor's toolbar: "Run until" prepared with the rule at the editor's caret line, for the reader to confirm. */
    void prepareUntil(String kind, String value) {
        int index = Arrays.asList(untilKind.getItems()).indexOf(kind);
        if (index >= 0) untilKind.select(index);
        untilText.setText(value);
        untilText.setFocus();
        untilText.selectAll();
    }

    void pause() {
        if (busy) {
            pauseRequested = true;
            setStatus("Pausing after the current slice…");
        }
    }

    void stop() {
        if (session == null) return;
        String target = session;
        // From here on the answers of commands still in flight belong to no session and are ignored.
        session = null;
        busy = false;
        pauseRequested = false;
        getOwnerSubapp().debugCommand(target, "stop", Map.of(), report -> { }, error -> { });
        getOwnerSubapp().clearDebugRows();
        setStatus(documentTitle + ": stopped");
        updateButtons();
    }

    void restart() {
        if (documentPath == null) return;
        getOwnerSubapp().restartDebug(documentPath, projectId);
    }

    private void command(String command, Map<String, String> extra) {
        if (session == null) {
            setStatus("No debugged run: open a program and press Debug on the editor's toolbar.");
            return;
        }
        if (busy) return;
        pauseRequested = false;
        Map<String, String> args = viewArgs(true);
        args.putAll(extra);
        send(command, args, true);
    }

    private void refreshState() {
        if (session == null || busy) return;
        send("state", viewArgs(true), true);
    }

    private Map<String, String> viewArgs(boolean full) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("millis", String.valueOf(SLICE_MS));
        if (full) {
            String filter = filterText.getText().strip();
            if (!filter.isEmpty()) args.put("filter", filter);
            if (mineOnly.getSelection()) args.put("mine", "true");
            if (changedOnly.getSelection()) args.put("changed", "true");
            args.put("offset", String.valueOf(offset));
            args.put("limit", String.valueOf(PAGE));
            args.put("history", String.valueOf(HISTORY));
        } else {
            args.put("limit", "0");
            args.put("history", "1");
        }
        return args;
    }

    private void send(String command, Map<String, String> args, boolean full) {
        busy = !command.equals("stop");
        requestFull = full;
        updateButtons();
        String target = session;
        getOwnerSubapp().debugCommand(target, command, args, report -> received(target, report), error -> failed(target, error));
    }

    private void received(String target, JsonNode report) {
        if (isDisposed() || !Objects.equals(target, session)) return;
        String reported = report.path("status").asText();
        showCounts(report);
        if (reported.equals("running")) {
            if (pauseRequested) {
                pauseRequested = false;
                send("pause", viewArgs(true), true);
            } else {
                send("continue", viewArgs(false), false);
            }
            return;
        }
        if (!requestFull) {
            // The long command ended in a slice that carried the counts only: ask for the views once.
            send("state", viewArgs(true), true);
            return;
        }
        busy = false;
        render(report);
    }

    private void failed(String target, String error) {
        if (isDisposed() || !Objects.equals(target, session)) return;
        busy = false;
        pauseRequested = false;
        if (error.contains("No such debug session")) session = null;
        setStatus(error);
        updateButtons();
    }

    // =========================================================================
    // Starting, run reports
    // =========================================================================

    /** Debug was pressed on an editor: the previous run is given up; the new one starts in the service. */
    void debugStarting(Path path, String project, String title, String projectName, String scope) {
        runHeading = "Debug of " + path + "   ·   project: " + (projectName.isEmpty() ? "none" : projectName) + "   ·   scope: " + scope;
        documentPath = path;
        projectId = project == null ? "" : project;
        documentTitle = title;
        session = null;
        last = null;
        history.clear();
        offset = 0;
        shownStep = -1;
        busy = true;
        status = "";
        stepText.setText("");
        renderedFiles.clear();
        renderedList.removeAll();
        renderedText.setText("");
        needsText.setText("");
        getOwnerSubapp().clearDebugRows();
        setStatus("Starting the debugged run of " + title + ", scope: " + scope + " (the syslib is loaded first)…");
        updateButtons();
    }

    /** The answer to a debug start: the session exists, nothing is evaluated yet. */
    void showDebugReport(JsonNode report) {
        if (isDisposed()) return;
        session = report.path("session").asText(null);
        busy = false;
        render(report);
        tabs.setSelection(stepsTab);
        if (session != null) send("state", viewArgs(true), true);
    }

    /** What the Run tab's report is about: the file, its project and the scope; the first line of the tab. */
    private String runHeading = "";

    void runStarted(Path path, String projectName, String scope) {
        runHeading = "Run of " + path + "   ·   project: " + (projectName.isEmpty() ? "none" : projectName) + "   ·   scope: " + scope;
        runText.setText(runHeading + "\nRunning…\n");
        tabs.setSelection(runTab);
    }

    void showRunReport(JsonNode report) {
        if (isDisposed()) return;
        StringBuilder text = new StringBuilder();
        if (!runHeading.isEmpty()) text.append(runHeading).append("\n\n");
        text.append("VERDICT ").append(report.path("verdict").asText()).append("   (").append(report.path("engine").asText()).append(", ")
                .append(report.path("millis").asLong()).append(" ms, ").append(report.path("facts").asInt()).append(" facts)\n\n");
        for (JsonNode answer : report.path("answers")) {
            text.append("?").append(answer.path("query").asText()).append("  =>  ").append(answer.path("answer").asText()).append('\n');
        }
        text.append('\n');
        for (JsonNode note : report.path("notes")) text.append("NOTE ").append(note.asText()).append('\n');
        for (JsonNode line : report.path("induced")) text.append(line.asText()).append('\n');
        text.append('\n');
        for (JsonNode line : report.path("log")) text.append(line.asText()).append('\n');
        runText.setText(text.toString());
        fillRenderedFromRun(report);
        tabs.setSelection(runTab);
    }

    void showError(String error) {
        if (isDisposed()) return;
        busy = false;
        setStatus(error.lines().findFirst().orElse(error));
        runText.setText(runHeading.isEmpty() ? error : runHeading + "\n\n" + error);
        updateButtons();
    }

    // =========================================================================
    // The views
    // =========================================================================

    private void setStatus(String text) {
        statusLabel.setText(text);
        statusLabel.setToolTipText(text);
        statusLabel.requestLayout();
    }

    private void showCounts(JsonNode report) {
        status = report.path("status").asText();
        String message = report.path("message").asText();
        setStatus(documentTitle + ": " + status + (message.isEmpty() ? "" : " — " + message) + "   ·   step " + report.path("steps").asInt()
                + "   ·   " + report.path("facts").asInt() + " facts   ·   " + report.path("records").asInt() + " records   ·   "
                + report.path("values").asInt() + " values   ·   " + report.path("todo").asInt() + " to do   ·   pass " + report.path("rounds").asInt());
    }

    private void render(JsonNode report) {
        last = report;
        showCounts(report);
        JsonNode current = report.path("current");
        fillRendered(report);
        fillNeeds(report);
        if (current.isMissingNode() || current.isNull()) {
            stepText.setText(renderedFiles.isEmpty() ? "No step yet."
                    : "No step yet. The higher-order run has written the code this run executes (the Rendered tab);\n"
                    + "every step is a sentence or rule of those files.");
        } else {
            // The editor follows the rule only when the run has moved: refreshing the views (a filter) leaves the focus alone.
            int number = current.path("number").asInt();
            showStep(current, number != shownStep);
            shownStep = number;
        }

        history.clear();
        stepsTable.setRedraw(false);
        stepsTable.removeAll();
        for (JsonNode step : report.path("history")) {
            history.add(step);
            TableItem item = new TableItem(stepsTable, SWT.NONE);
            List<String> changes = new ArrayList<>();
            for (JsonNode change : step.path("changes")) changes.add(change.asText());
            item.setText(new String[]{step.path("number").asText(), step.path("kind").asText(), step.path("rule").asText(), String.join(";  ", changes)});
            if (step.path("mine").asBoolean()) item.setForeground(mineColor);
        }
        if (stepsTable.getItemCount() > 0) {
            stepsTable.setSelection(stepsTable.getItemCount() - 1);
            stepsTable.showSelection();
        }
        stepsTable.setRedraw(true);

        fillFacts(report);
        recordsTable.setRedraw(false);
        recordsTable.removeAll();
        for (JsonNode record : report.path("recordList")) {
            TableItem item = new TableItem(recordsTable, SWT.NONE);
            item.setText(new String[]{record.path("text").asText(), record.path("holds").asText(), record.path("result").asText(),
                    record.path("step").asText()});
            mark(item, record);
        }
        recordsTable.setRedraw(true);
        int facts = report.path("factTotal").asInt();
        int records = report.path("recordTotal").asInt();
        int shownFacts = report.path("factList").size();
        pageLabel.setText(facts == 0 && records == 0 ? "nothing matches"
                : "facts " + (shownFacts == 0 ? 0 : offset + 1) + "–" + (offset + shownFacts) + " of " + facts + ",   records "
                        + (report.path("recordList").size() == 0 ? 0 : offset + 1) + "–" + (offset + report.path("recordList").size()) + " of " + records);
        pageLabel.requestLayout();

        todoList.setRedraw(false);
        todoList.removeAll();
        for (JsonNode item : report.path("todoList")) todoList.add(item.asText());
        if (report.path("todo").asInt() > todoList.getItemCount()) {
            todoList.add("… " + (report.path("todo").asInt() - todoList.getItemCount()) + " more");
        }
        todoList.setRedraw(true);

        answersTable.setRedraw(false);
        answersTable.removeAll();
        for (JsonNode answer : report.path("answers")) {
            TableItem item = new TableItem(answersTable, SWT.NONE);
            item.setText(new String[]{"?" + answer.path("query").asText(), answer.path("answer").asText()});
        }
        for (JsonNode contradiction : report.path("contradictions")) {
            TableItem item = new TableItem(answersTable, SWT.NONE);
            item.setText(new String[]{"CONTRADICTION", contradiction.asText()});
            item.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_RED));
        }
        answersTable.setRedraw(true);
        updateButtons();
    }

    private void fillFacts(JsonNode report) {
        factsTree.setRedraw(false);
        factsTree.removeAll();
        if (groupByValue.getSelection()) {
            Map<String, List<JsonNode>> byValue = new TreeMap<>();
            Set<String> mineValues = new HashSet<>();
            for (JsonNode fact : report.path("factList")) {
                for (JsonNode value : fact.path("about")) {
                    byValue.computeIfAbsent(value.asText(), key -> new ArrayList<>()).add(fact);
                    if (fact.path("mine").asBoolean()) mineValues.add(value.asText());
                }
            }
            List<String> order = new ArrayList<>(byValue.keySet());
            order.sort(Comparator.comparing((String value) -> !mineValues.contains(value)).thenComparing(Comparator.naturalOrder()));
            for (String value : order) {
                List<JsonNode> facts = byValue.get(value);
                TreeItem group = new TreeItem(factsTree, SWT.NONE);
                group.setText(new String[]{value + "   (" + facts.size() + ")", "", "", ""});
                if (mineValues.contains(value)) group.setForeground(mineColor);
                boolean changed = false;
                for (JsonNode fact : facts) {
                    factItem(new TreeItem(group, SWT.NONE), fact);
                    changed |= fact.path("changed").asBoolean();
                }
                if (changed) {
                    group.setBackground(changedColor);
                    group.setExpanded(true);
                }
            }
        } else {
            for (JsonNode fact : report.path("factList")) factItem(new TreeItem(factsTree, SWT.NONE), fact);
        }
        factsTree.setRedraw(true);
    }

    private void factItem(TreeItem item, JsonNode fact) {
        item.setText(new String[]{fact.path("text").asText(), fact.path("truth").asText(), fact.path("step").asText(), fact.path("rule").asText()});
        if (fact.path("changed").asBoolean()) item.setBackground(changedColor);
        if (fact.path("mine").asBoolean()) item.setForeground(mineColor);
    }

    private void mark(TableItem item, JsonNode node) {
        if (node.path("changed").asBoolean()) item.setBackground(changedColor);
        if (node.path("mine").asBoolean()) item.setForeground(mineColor);
    }

    /** One step in the pane on the left; with {@code follow}, its rule's row is shown in the editor. */
    private void showStep(JsonNode step, boolean follow) {
        StringBuilder text = new StringBuilder();
        text.append("Step ").append(step.path("number").asInt()).append("   ").append(step.path("kind").asText()).append("   ")
                .append(step.path("rule").asText()).append('\n');
        text.append(step.path("text").asText()).append("\n\n");
        if (step.path("names").size() > 0) {
            text.append("Names\n");
            for (JsonNode binding : step.path("names")) {
                text.append("   ").append(binding.path("name").asText()).append(" = ").append(binding.path("value").asText()).append('\n');
            }
            text.append('\n');
        }
        if (step.path("reads").size() > 0) {
            text.append("It read\n");
            for (JsonNode fact : step.path("reads")) {
                text.append("   ").append(fact.path("text").asText()).append(" is ").append(fact.path("truth").asText())
                        .append("      (step ").append(fact.path("step").asInt()).append(", ").append(fact.path("rule").asText()).append(")\n");
            }
            text.append('\n');
        }
        text.append("It changed\n");
        for (JsonNode change : step.path("changes")) text.append("   ").append(change.asText()).append('\n');
        stepText.setText(text.toString());
        String file = step.path("file").asText("");
        int line = step.path("line").asInt(0);
        if (follow && followRule.getSelection() && !file.isEmpty() && line > 0) {
            try {
                getOwnerSubapp().showRuleRow(Path.of(file), line, projectId);
            } catch (RuntimeException ex) {
                log.warn("Cannot show the rule row {}:{}: {}", file, line, ex.toString());
            }
        }
    }

    void applyStateTo(ElogEditorFrame editor) {
        boolean live = session != null && !status.equals("finished") && !status.equals("stopped");
        editor.updateDebugButtons(live, busy, session != null);
    }

    private void updateButtons() {
        if (stepButton == null || stepButton.isDisposed()) return;
        boolean live = session != null && !status.equals("finished") && !status.equals("stopped");
        stepButton.setEnabled(live && !busy);
        mineButton.setEnabled(live && !busy);
        endButton.setEnabled(live && !busy);
        untilButton.setEnabled(live && !busy);
        pauseButton.setEnabled(session != null && busy);
        stopButton.setEnabled(session != null);
        restartButton.setEnabled(documentPath != null && !busy);
        getOwnerSubapp().debugStateChanged(live, busy, session != null);
    }
}
