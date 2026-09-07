package com.sodol.japp.subapps.elog_editor;

import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogGrammar;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.LineBackgroundEvent;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.concurrent.Future;

public class ElogEditorFrame extends ContentFrame implements DS_SingleRowCfg, EditableFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static int untitledCounter;

    private enum Ink { KEYWORD, PREDICATE, COMMENT, STRING, NUMBER, OPERATOR, BRACKET, ERROR, MCP }

    @DS_ORM protected Path filePath;
    @DS_ORM protected int caretOffset;
    @DS_ORM protected int topLine;
    @DS_ORM private boolean mcpMode;
    @DS_ORM private String collaborationSessionId;
    protected StyledText text;
    protected ElogUndo undo;
    protected ElogEditing editing;
    protected ElogFindBar findBar;
    protected ElogGrammar.Analysis analysis;
    protected long revision;

    private final int untitledNumber = ++untitledCounter;
    private final Runnable analysisTimer = this::submitAnalysis;
    private final EnumMap<Ink, Color> colors = new EnumMap<>(Ink.class);
    private ElogFile.Contents saved;
    private Canvas gutter;
    private Label status;
    private SectionedBar3 toolbar;
    private ToolbarButton saveButton;
    private ToolbarButton reloadButton;
    private ToolbarButton saveAsButton;
    private ToolbarButton replaceButton;
    private Button mcpModeButton;
    private Combo sessionCombo;
    private List<McpSessionProvider.Session> sessions = List.of();
    private int highlightedLine = -1;
    private Path protectedPath;
    private String externalError;
    private ToolbarButton undoButton;
    private ToolbarButton redoButton;
    private Font font;
    private Future<?> pendingAnalysis;
    private boolean dirty;
    private boolean externalChange;
    private String analysisError;
    private int gutterWidth;
    private Menu contextMenu;

    public ElogEditorFrame(ElogEditorSubapp owner, Path path, ElogFile.Contents contents) {
        super(owner);
        filePath = path;
        saved = contents;
        if (path != null) {
            loadCfg(documentSettingsPath());
            filePath = path;
        }
    }

    @Override
    public ElogEditorSubapp getOwnerSubapp() {
        return (ElogEditorSubapp) super.getOwnerSubapp();
    }

    @Override
    public String getTitle() {
        String name = filePath == null ? "Untitled-" + untitledNumber + ".elog" : filePath.getFileName().toString();
        return (dirty ? "*" : "") + name;
    }

    @Override
    public PanelName getDefaultPanel() { return PanelName.CENTER_LEFT; }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        createToolbar();
        findBar = new ElogFindBar(this);
        Composite body = new Composite(this, SWT.NONE);
        body.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout bodyLayout = new GridLayout(2, false);
        bodyLayout.marginWidth = 0;
        bodyLayout.marginHeight = 0;
        bodyLayout.horizontalSpacing = 0;
        body.setLayout(bodyLayout);

        gutter = new Canvas(body, SWT.DOUBLE_BUFFERED);
        gutter.setLayoutData(new GridData(SWT.LEFT, SWT.FILL, false, true));
        gutter.setBackground(getDisplay().getSystemColor(SWT.COLOR_WIDGET_LIGHT_SHADOW));
        text = new StyledText(body, SWT.MULTI | SWT.H_SCROLL | SWT.V_SCROLL);
        text.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        text.setMargins(6, 2, 4, 2);
        text.setBackground(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        text.setForeground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        text.setText(saved.text());
        undo = new ElogUndo(this);
        editing = new ElogEditing(this);
        text.addVerifyKeyListener(editing::keyPressed);
        text.addCaretListener(this::caretMoved);
        text.addPaintListener(this::paintEditor);
        text.addLineBackgroundListener(this::lineBackground);
        text.addListener(SWT.FocusIn, this::focusChanged);
        gutter.addPaintListener(this::paintGutter);
        addListener(SWT.Dispose, this::disposeResources);

        Composite footer = new Composite(this, SWT.NONE);
        footer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        footer.setLayout(new GridLayout(1, false));
        status = new Label(footer, SWT.NONE);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        createContextMenu();
        refreshSessions();
        applyMcpMode();
        restorePosition(caretOffset, topLine);
        onAppConfigChanged();
        requestAnalysis();
        updateStatus();
    }

    private void createToolbar() {
        toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        SectionedBar3.ToolbarSection files = toolbar.getSectionLeft();
        saveButton = files.addButton("Save", "Save this document", this::saveDocument);
        saveAsButton = files.addButton("Save as...", "Save this document to another file", this::saveAs);
        reloadButton = files.addButton("Reload", "Reload this document from disk", this::reloadFromDisk);

        SectionedBar3.ToolbarSection edits = toolbar.getSectionCenter();
        undoButton = edits.addButton("Undo", "Undo (Ctrl+Z)", this::undoFromToolbar);
        redoButton = edits.addButton("Redo", "Redo (Ctrl+Shift+Z)", this::redoFromToolbar);
        edits.addButton("Find", "Find (Ctrl+F)", this::findFromToolbar);
        replaceButton = edits.addButton("Replace", "Replace (Ctrl+R)", this::replaceFromToolbar);
        SectionedBar3.ToolbarSection collaboration = toolbar.getSectionRight();
        collaboration.addButton("Syntax", "Show syntax details", this::showDetails);
        sessionCombo = new Combo(edits.getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        sessionCombo.setLayoutData(new RowData(220, SWT.DEFAULT));
        sessionCombo.setVisibleItemCount(12);
        sessionCombo.addListener(SWT.Selection, this::sessionChosen);
        sessionCombo.addListener(SWT.FocusIn, this::focusChanged);
        mcpModeButton = new Button(collaboration.getComposite(), SWT.CHECK);
        mcpModeButton.setText("MCP mode");
        mcpModeButton.addListener(SWT.Selection, this::mcpModeChanged);
        mcpModeButton.addListener(SWT.FocusIn, this::focusChanged);
        toolbar.requestLayout();
    }

    private void updateToolbar() {
        saveButton.setEnabled(isUserEditable() && (dirty || filePath == null));
        saveAsButton.setEnabled(isUserEditable());
        replaceButton.setEnabled(isUserEditable());
        mcpModeButton.setSelection(mcpMode);
        mcpModeButton.setEnabled(mcpMode || (filePath != null && !dirty && selectedSessionAvailable()));
        mcpModeButton.setToolTipText("Save the document and choose an MCP session to enable collaboration. "
                + "MCP mode is read-only and automatically reloads external changes.");
        reloadButton.setEnabled(filePath != null);
        undoButton.setEnabled(undo.canUndo());
        redoButton.setEnabled(undo.canRedo());
    }

    boolean isUserEditable() { return !mcpMode; }

    boolean isMcpMode() { return mcpMode; }

    boolean allowsGuidedReading(String sessionId) {
        return !isDisposed() && filePath != null && mcpMode && sessionId != null
                && sessionId.equals(collaborationSessionId);
    }

    Integer highlightedRow() { return highlightedLine < 0 ? null : highlightedLine + 1; }

    private Path documentSettingsPath() {
        String key = UUID.nameUUIDFromBytes(filePath.toUri().toString()
                .getBytes(StandardCharsets.UTF_8)).toString();
        return getApp().getConfigDirectory().resolve("ElogEditorFiles").resolve(key + ".json");
    }

    private void saveDocumentSettings() {
        if (filePath == null) return;
        saveInnerUISettings();
        saveCfg(documentSettingsPath());
    }

    void refreshSessions() {
        if (isDisposed() || sessionCombo == null || sessionCombo.isDisposed()) return;
        List<McpSessionProvider.Session> current = getOwnerSubapp().collaborationSessions();
        if (!current.equals(sessions) || sessionCombo.getItemCount() == 0) {
            sessions = List.copyOf(current);
            sessionCombo.removeAll();
            sessionCombo.add(collaborationSessionId != null && !selectedSessionAvailable()
                    ? "Selected session unavailable" : "Choose MCP session...");
            for (McpSessionProvider.Session session : sessions) {
                String id = session.id().substring(session.id().lastIndexOf(':') + 1);
                sessionCombo.add(session.label() + " [" + id.substring(0, Math.min(8, id.length())) + "]");
            }
            selectCurrentSession();
        }
        if (!selectedSessionAvailable()) clearHighlight();
        updateToolbar();
        updateStatus();
    }

    private boolean selectedSessionAvailable() {
        for (McpSessionProvider.Session session : sessions) {
            if (session.id().equals(collaborationSessionId)) return true;
        }
        return false;
    }

    private void selectCurrentSession() {
        int selected = 0;
        String label = collaborationSessionId == null ? "Choose a collaboration session"
                : "Selected session unavailable: " + collaborationSessionId;
        for (int i = 0; i < sessions.size(); i++) {
            if (sessions.get(i).id().equals(collaborationSessionId)) {
                selected = i + 1;
                label = sessions.get(i).label() + "\n" + collaborationSessionId;
                break;
            }
        }
        sessionCombo.select(selected);
        sessionCombo.setToolTipText(label);
    }

    private void sessionChosen(Event event) {
        int index = sessionCombo.getSelectionIndex() - 1;
        collaborationSessionId = index >= 0 && index < sessions.size() ? sessions.get(index).id() : null;
        clearHighlight();
        sessionCombo.setItem(0, "Choose MCP session...");
        selectCurrentSession();
        saveDocumentSettings();
        updateToolbar();
        updateStatus();
        log.debug("Elog collaboration session for {}: {}", filePath, collaborationSessionId);
    }

    private void mcpModeChanged(Event event) {
        boolean requested = mcpModeButton.getSelection();
        refreshSessions();
        if (requested && (dirty || filePath == null || !selectedSessionAvailable())) {
            getOwnerSubapp().showError("Cannot enable MCP mode",
                    "Save the document and choose an available MCP session first.");
            updateToolbar();
            return;
        }
        // Read before changing modes, so a stale buffer never becomes editable or receives a marker.
        try {
            synchronizeFromDisk();
        } catch (IOException ex) {
            recordExternalError(ex);
            getOwnerSubapp().showError("Cannot change MCP mode", ex.getMessage());
            updateToolbar();
            return;
        }
        mcpMode = requested;
        clearHighlight();
        applyMcpMode();
        saveDocumentSettings();
        log.debug("Elog MCP mode for {}: {}", filePath, mcpMode);
    }

    private void applyMcpMode() {
        text.setEditable(isUserEditable());
        findBar.setEditingEnabled(isUserEditable());
        refreshProtection();
        updateMenus();
        updateStatus();
    }

    private void refreshProtection() {
        if (protectedPath != null && (mcpMode || !protectedPath.equals(filePath))) {
            GlobalsSharedBetweenSubapps.unprotectFile(protectedPath);
            protectedPath = null;
        }
        if (!mcpMode && filePath != null && protectedPath == null) {
            GlobalsSharedBetweenSubapps.protectFile(filePath);
            protectedPath = filePath;
        }
    }

    private void lineBackground(LineBackgroundEvent event) {
        if (highlightedLine >= 0 && text.getLineAtOffset(event.lineOffset) == highlightedLine) {
            event.lineBackground = colors.get(Ink.MCP);
        }
    }

    private void clearHighlight() {
        if (highlightedLine < 0) return;
        highlightedLine = -1;
        if (text != null && !text.isDisposed()) text.redraw();
        if (gutter != null && !gutter.isDisposed()) gutter.redraw();
    }

    ElogEditorSubapp.HighlightResult highlightRow(String sessionId, Integer row, boolean reveal) throws IOException {
        refreshSessions();
        if (!mcpMode) throw new IllegalStateException("MCP mode is disabled for this file.");
        if (!Objects.equals(sessionId, collaborationSessionId)) {
            throw new IllegalStateException("This MCP session is not selected for this file.");
        }
        if (!selectedSessionAvailable()) throw new IllegalStateException("The selected MCP session is closed.");
        if (row == null) {
            clearHighlight();
            updateStatus();
            return new ElogEditorSubapp.HighlightResult(text.getLineCount(), null);
        }
        try {
            synchronizeFromDisk();
        } catch (IOException ex) {
            recordExternalError(ex);
            throw ex;
        }
        if (row < 1 || row > text.getLineCount()) {
            throw new IllegalArgumentException("Row " + row + " is outside 1.." + text.getLineCount() + ".");
        }
        if (reveal) {
            getApp().showAndActivateFrame(this);
            // Activation can reload the file again through the frame's focus callback.
            if (externalError != null) throw new IOException(externalError);
            if (row > text.getLineCount()) {
                throw new IllegalArgumentException("Row " + row + " is outside 1.." + text.getLineCount() + ".");
            }
        }
        highlightedLine = row - 1;
        if (reveal) {
            int y = text.getLinePixel(highlightedLine);
            if (y < 0 || y + text.getLineHeight() > text.getClientArea().height) {
                text.setTopIndex(Math.max(0, highlightedLine - 2));
            }
        }
        text.redraw();
        gutter.redraw();
        updateStatus();
        log.debug("Elog highlight {} row {} for {}", filePath, row, sessionId);
        return new ElogEditorSubapp.HighlightResult(text.getLineCount(), text.getLine(highlightedLine));
    }

    private void undoFromToolbar() {
        text.setFocus();
        editing.perform(ElogEditing.Action.UNDO);
    }

    private void redoFromToolbar() {
        text.setFocus();
        editing.perform(ElogEditing.Action.REDO);
    }

    private void findFromToolbar() { findBar.show(false); }

    private void replaceFromToolbar() { findBar.show(true); }

    void focusChanged(Event event) { updateMenus(); }

    void documentChanged() {
        clearHighlight();
        revision++;
        analysis = null;
        analysisError = null;
        dirty = !text.getText().equals(saved.text());
        if (editing != null) editing.clearSelectionHistory();
        updateTabText();
        updateMenus();
        updateGutterWidth();
        requestAnalysis();
        updateStatus();
    }

    void requestAnalysis() {
        if (isDisposed()) return;
        getDisplay().timerExec(-1, analysisTimer);
        getDisplay().timerExec(120, analysisTimer);
    }

    private void submitAnalysis() {
        if (isDisposed()) return;
        if (pendingAnalysis != null) pendingAnalysis.cancel(false);
        pendingAnalysis = getOwnerSubapp().analyze(this, revision, text.getText());
    }

    void applyAnalysis(ElogGrammar.Analysis result, String error) {
        analysis = result;
        analysisError = error;
        applyColors();
        updateStatus();
        text.redraw();
    }

    private Ink ink(String name) {
        if (name.startsWith("KEYWORD_")) return Ink.KEYWORD;
        if (name.startsWith("PREDICATE_")) return Ink.PREDICATE;
        if (name.startsWith("COMMENT_")) return Ink.COMMENT;
        if (name.startsWith("STRING_")) return Ink.STRING;
        if (name.startsWith("NUMBER_")) return Ink.NUMBER;
        if (name.startsWith("OP_") || name.startsWith("PACKAGE_")) return Ink.OPERATOR;
        if (name.startsWith("BRACKET_")) return Ink.BRACKET;
        if (name.startsWith("ERROR_")) return Ink.ERROR;
        return null;
    }

    private void applyColors() {
        if (analysis == null) return;
        List<StyleRange> styles = new ArrayList<>();
        for (ElogGrammar.Span token : analysis.tokens()) {
            Ink ink = ink(token.name());
            if (ink == null || token.length() == 0) continue;
            StyleRange style = new StyleRange(token.start(), token.length(), colors.get(ink), null);
            if (ink == Ink.KEYWORD) style.fontStyle = SWT.BOLD;
            if (ink == Ink.ERROR) {
                style.underline = true;
                style.underlineStyle = SWT.UNDERLINE_SQUIGGLE;
            }
            styles.add(style);
        }
        text.setStyleRanges(styles.toArray(StyleRange[]::new));
    }

    @Override
    public void onAppConfigChanged() {
        if (text == null || text.isDisposed()) return;
        ElogEditorSubapp owner = getOwnerSubapp();
        toolbar.updateFont(getApp().getAppFontDataCfg().toFontData());
        FontDataCfg config = owner.editorFont;
        Font replacement = Global_UI_Utils.createFont(config.toFontData());
        text.setFont(replacement);
        gutter.setFont(replacement);
        if (font != null) font.dispose();
        font = replacement;
        text.setTabs(Math.max(1, Math.min(owner.tabWidth, 16)));
        text.setStyleRanges(new StyleRange[0]);
        for (Color color : colors.values()) color.dispose();
        colors.clear();
        colors.put(Ink.KEYWORD, color(owner.keywordColor, 0x000080));
        colors.put(Ink.PREDICATE, color(owner.predicateColor, 0x660E7A));
        colors.put(Ink.COMMENT, color(owner.commentColor, 0x667766));
        colors.put(Ink.STRING, color(owner.stringColor, 0x067D17));
        colors.put(Ink.NUMBER, color(owner.numberColor, 0x1750A5));
        colors.put(Ink.OPERATOR, color(owner.operatorColor, 0x505050));
        colors.put(Ink.BRACKET, new Color(getDisplay(), 50, 70, 100));
        colors.put(Ink.ERROR, new Color(getDisplay(), 190, 30, 30));
        colors.put(Ink.MCP, new Color(getDisplay(), 255, 244, 194));
        applyColors();
        updateGutterWidth();
        text.redraw();
    }

    private Color color(String value, int fallback) {
        int rgb = fallback;
        try {
            if (value == null || !value.matches("#[0-9A-Fa-f]{6}")) throw new IllegalArgumentException();
            rgb = Integer.parseInt(value.substring(1), 16);
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid ElogEditor color {}; using {}", value, String.format("#%06x", fallback));
        }
        return new Color(getDisplay(), (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
    }

    private void updateGutterWidth() {
        GC gc = new GC(gutter);
        int width;
        try {
            gc.setFont(font);
            width = gc.textExtent(Integer.toString(text.getLineCount())).x + 14;
        } finally {
            gc.dispose();
        }
        if (width != gutterWidth) {
            gutterWidth = width;
            ((GridData) gutter.getLayoutData()).widthHint = width;
            gutter.getParent().layout();
        }
        gutter.redraw();
    }

    private void paintGutter(PaintEvent event) {
        int currentLine = text.getLineAtOffset(text.getCaretOffset());
        int height = gutter.getClientArea().height;
        for (int line = text.getLineIndex(0); line < text.getLineCount(); line++) {
            int y = text.getLinePixel(line);
            if (y > height) break;
            if (line == highlightedLine) {
                event.gc.setBackground(colors.get(Ink.MCP));
                event.gc.fillRectangle(0, y, gutter.getClientArea().width, text.getLineHeight());
            }
            String number = Integer.toString(line + 1);
            event.gc.setForeground(getDisplay().getSystemColor(
                    line == currentLine ? SWT.COLOR_BLACK : SWT.COLOR_DARK_GRAY));
            event.gc.drawText(number, gutter.getClientArea().width - event.gc.textExtent(number).x - 6, y, true);
        }
    }

    private void paintEditor(PaintEvent event) {
        gutter.redraw();
        if (analysis == null) return;
        int caret = text.getCaretOffset();
        Integer other = analysis.matchingBrackets().get(caret);
        int position = caret;
        if (other == null && caret > 0) {
            position = caret - 1;
            other = analysis.matchingBrackets().get(position);
        }
        if (other != null) {
            event.gc.setForeground(colors.get(Ink.BRACKET));
            outline(event.gc, position);
            outline(event.gc, other);
        }
    }

    private void outline(GC gc, int offset) {
        if (offset >= text.getCharCount()) return;
        Rectangle bounds = text.getTextBounds(offset, offset);
        gc.drawRectangle(bounds.x, bounds.y, Math.max(1, bounds.width - 1), Math.max(1, bounds.height - 1));
    }

    private void caretMoved(org.eclipse.swt.custom.CaretEvent event) {
        updateStatus();
        gutter.redraw();
        text.redraw();
    }

    void updateStatus() {
        if (status == null || status.isDisposed()) return;
        int caret = text.getCaretOffset();
        int line = text.getLineAtOffset(caret);
        String delimiter = saved.delimiter().equals("\r\n") ? "CRLF" : saved.delimiter().equals("\n") ? "LF" : "CR";
        String sourceStatus = analysisError != null ? analysisError
                : analysis == null ? "Analyzing" : analysis.issues().size() + " syntax issues";
        String grammarStatus = getOwnerSubapp().grammarStatus();
        String firstGrammarLine = grammarStatus.split("\n", 2)[0];
        status.setText("Ln " + (line + 1) + ", Col " + (caret - text.getOffsetAtLine(line) + 1)
                + "   " + saved.charset().name() + "  " + delimiter
                + (mcpMode ? "   MCP mode (read-only)" : "")
                + (mcpMode && !selectedSessionAvailable() ? "   MCP SESSION UNAVAILABLE" : "")
                + (highlightedLine >= 0 ? "   MCP row " + (highlightedLine + 1) : "")
                + (externalError != null ? "   Reload failed: " + externalError
                        : externalChange ? "   FILE CHANGED ON DISK" : "")
                + "   " + sourceStatus + "   " + firstGrammarLine);
        status.setToolTipText((filePath == null ? getTitle() : filePath.toString()) + "\n" + grammarStatus);
    }

    private void showDetails() {
        StringBuilder message = new StringBuilder(getOwnerSubapp().grammarStatus());
        message.append("\n\nSyntax checks use the current editor grammar.");
        if (analysisError != null) message.append("\n").append(analysisError);
        if (analysis != null) {
            for (ElogGrammar.Issue issue : analysis.issues()) {
                message.append("\n").append(issue.message());
                if (message.length() > 12000) break;
            }
            if (analysis.issues().isEmpty()) message.append("\nNo syntax issues.");
        }
        MessageBox dialog = new MessageBox(getShell(), SWT.OK | SWT.ICON_INFORMATION);
        dialog.setText("ElogEditor syntax");
        dialog.setMessage(message.toString());
        dialog.open();
    }

    void checkExternalChange() {
        if (filePath == null || isDisposed()) return;
        try {
            if (mcpMode) synchronizeFromDisk();
            else {
                externalChange = !ElogFile.unchanged(filePath, saved);
                externalError = null;
                updateStatus();
            }
        } catch (IOException ex) {
            recordExternalError(ex);
        }
    }

    private void recordExternalError(IOException ex) {
        if (!Objects.equals(externalError, ex.getMessage())) log.warn("Cannot reload Elog file {}", filePath, ex);
        externalChange = true;
        externalError = ex.getMessage() == null ? ex.toString() : ex.getMessage();
        clearHighlight();
        updateStatus();
    }

    private void synchronizeFromDisk() throws IOException {
        if (dirty) throw new IOException("The editor has unsaved changes.");
        ElogFile.Contents replacement = ElogFile.read(filePath);
        if (!Arrays.equals(saved.bytes(), replacement.bytes())) replaceFromDisk(replacement);
        externalChange = false;
        externalError = null;
        updateStatus();
    }

    private void replaceFromDisk(ElogFile.Contents replacement) {
        Point selection = text.getSelection();
        int caret = text.getCaretOffset();
        int top = text.getTopIndex();
        int horizontal = text.getHorizontalPixel();
        saved = replacement;
        externalChange = false;
        externalError = null;
        undo.reset(saved.text());
        int start = Math.min(selection.x, text.getCharCount());
        int end = Math.min(selection.y, text.getCharCount());
        if (caret == selection.x) text.setSelection(end, start);
        else text.setSelection(start, end);
        text.setTopIndex(Math.min(top, text.getLineCount() - 1));
        text.setHorizontalPixel(horizontal);
        updateStatus();
    }

    String delimiter() { return saved.delimiter(); }

    public boolean saveDocument() {
        if (!isUserEditable()) return false;
        return filePath == null ? saveAs() : saveTo(filePath);
    }

    public boolean saveAs() {
        if (!isUserEditable()) return false;
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save Elog document");
        dialog.setFilterExtensions(new String[]{"*.elog", "*.*"});
        dialog.setFilterNames(new String[]{"Elog documents (*.elog)", "All files"});
        dialog.setOverwrite(true);
        dialog.setFileName(filePath == null ? "Untitled-" + untitledNumber + ".elog" : filePath.getFileName().toString());
        if (filePath != null) dialog.setFilterPath(filePath.getParent().toString());
        else if (!getOwnerSubapp().lastDirectory.isEmpty()) dialog.setFilterPath(getOwnerSubapp().lastDirectory);
        String selected = dialog.open();
        return selected != null && saveTo(Path.of(selected));
    }

    private boolean saveTo(Path target) {
        if (!isUserEditable()) return false;
        try {
            Path path = ElogFile.canonicalPath(target);
            ElogEditorFrame other = getOwnerSubapp().findOpen(path);
            if (other != null && other != this) {
                getOwnerSubapp().showError("File already open", "This file is open in another ElogEditor tab:\n" + path);
                return false;
            }
            if (path.equals(filePath) && !ElogFile.unchanged(path, saved)
                    && !confirm("File changed on disk", "Overwrite the external changes to\n" + path + "?")) return false;
            ElogFile.Contents written = ElogFile.write(path, text.getText(), saved);
            Path previousPath = filePath;
            saved = written;
            filePath = path;
            dirty = false;
            externalChange = false;
            externalError = null;
            refreshProtection();
            saveDocumentSettings();
            getOwnerSubapp().pathChanged(this, previousPath, path);
            updateTabText();
            updateMenus();
            updateStatus();
            log.info("Saved Elog document {}", path);
            return true;
        } catch (IOException ex) {
            log.error("Cannot save Elog document {}", target, ex);
            getOwnerSubapp().showError("Cannot save file", target + "\n\n" + ex.getMessage());
            return false;
        }
    }

    private boolean confirm(String title, String message) {
        MessageBox dialog = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        dialog.setText(title);
        dialog.setMessage(message);
        return dialog.open() == SWT.YES;
    }

    void reloadFromDisk() {
        if (filePath == null) return;
        if (dirty && !confirm("Reload file", "Discard unsaved changes to " + getTitle() + "?")) return;
        try {
            replaceFromDisk(ElogFile.read(filePath));
        } catch (IOException ex) {
            log.error("Cannot reload Elog document {}", filePath, ex);
            getOwnerSubapp().showError("Cannot reload file", ex.getMessage());
        }
    }

    @Override
    public boolean isDirty() { return dirty; }

    @Override
    public void save(Runnable onComplete) {
        saveDocument();
        onComplete.run();
    }

    @Override
    public void revertToSaved() { undo.reset(saved.text()); }

    @Override
    public void handleCloseRequest() { close(); }

    @Override
    public com.fasterxml.jackson.databind.node.ObjectNode getPersistenceSuffix() {
        saveInnerUISettings();
        return super.getPersistenceSuffix();
    }

    @Override
    public void saveInnerUISettings() {
        if (text == null || text.isDisposed()) return;
        caretOffset = text.getCaretOffset();
        topLine = text.getTopIndex();
    }

    void restorePosition(int caret, int top) {
        text.setSelection(Math.min(Math.max(0, caret), text.getCharCount()));
        text.setTopIndex(Math.min(Math.max(0, top), text.getLineCount() - 1));
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition transition) {
        if (transition.gainedFocus()) {
            getApp().getMenu().setRedoAccelerator(SWT.CTRL | SWT.SHIFT | 'Z', "Ctrl+Shift+Z");
            updateMenus();
            checkExternalChange();
        } else if (transition.lostFocus()) {
            releaseMenus();
        }
    }

    void updateMenus() {
        if (text == null || isDisposed()) return;
        updateToolbar();
        if (getFrameState() != FrameState.ACTIVE_FOCUS) return;
        BaseAppMenu menu = getApp().getMenu();
        getApp().setSaveHandler(getOwnerSubapp()::saveAll);
        menu.setSaveAsHandler(isUserEditable() ? this::saveAs : null);
        boolean sourceFocus = getDisplay().getFocusControl() == text;
        boolean searchFocus = getDisplay().getFocusControl() instanceof Text;
        menu.setUndoHandler(sourceFocus && undo.canUndo() ? undo::undo : null);
        menu.setRedoHandler(sourceFocus && undo.canRedo() ? undo::redo : null);
        menu.setCutHandler(searchFocus || (sourceFocus && isUserEditable()) ? this::cut : null);
        menu.setCopyHandler(searchFocus || sourceFocus ? this::copy : null);
        menu.setPasteHandler(searchFocus || (sourceFocus && isUserEditable()) ? this::paste : null);
        menu.setSelectAllHandler(searchFocus || sourceFocus ? this::selectAll : null);
    }

    private void releaseMenus() {
        BaseAppMenu menu = getApp().getMenu();
        getApp().setSaveHandler(null);
        menu.setSaveAsHandler(null);
        menu.setUndoHandler(null);
        menu.setRedoHandler(null);
        menu.setCutHandler(null);
        menu.setCopyHandler(null);
        menu.setPasteHandler(null);
        menu.setSelectAllHandler(null);
        menu.setRedoAccelerator(SWT.CTRL | 'Y', "Ctrl+Y");
    }

    private void cut() {
        if (getDisplay().getFocusControl() instanceof Text field) field.cut();
        else editing.perform(ElogEditing.Action.CUT);
    }

    private void copy() {
        if (getDisplay().getFocusControl() instanceof Text field) field.copy();
        else editing.perform(ElogEditing.Action.COPY);
    }

    private void paste() {
        if (getDisplay().getFocusControl() instanceof Text field) field.paste();
        else editing.perform(ElogEditing.Action.PASTE);
    }

    private void selectAll() {
        if (getDisplay().getFocusControl() instanceof Text field) field.selectAll();
        else text.selectAll();
    }

    private void createContextMenu() {
        contextMenu = new Menu(text);
        addContextActions(contextMenu, ElogEditing.Action.UNDO, ElogEditing.Action.REDO);
        new MenuItem(contextMenu, SWT.SEPARATOR);
        addContextActions(contextMenu, ElogEditing.Action.CUT, ElogEditing.Action.COPY,
                ElogEditing.Action.PASTE, ElogEditing.Action.SELECT_ALL);
        new MenuItem(contextMenu, SWT.SEPARATOR);
        Menu lines = contextSubmenu("Lines and comments");
        addContextActions(lines, ElogEditing.Action.DUPLICATE, ElogEditing.Action.DELETE_LINE,
                ElogEditing.Action.MOVE_UP, ElogEditing.Action.MOVE_DOWN,
                ElogEditing.Action.INDENT, ElogEditing.Action.UNINDENT,
                ElogEditing.Action.LINE_COMMENT, ElogEditing.Action.BLOCK_COMMENT,
                ElogEditing.Action.JOIN_LINES, ElogEditing.Action.NEW_LINE,
                ElogEditing.Action.NEW_LINE_BEFORE);
        Menu selection = contextSubmenu("Selection and navigation");
        addContextActions(selection, ElogEditing.Action.EXTEND, ElogEditing.Action.SHRINK,
                ElogEditing.Action.MATCH_BRACKET, ElogEditing.Action.GO_LINE,
                ElogEditing.Action.PREVIOUS_TAB, ElogEditing.Action.NEXT_TAB);
        addContextActions(contextMenu, ElogEditing.Action.FIND, ElogEditing.Action.REPLACE);
        new MenuItem(contextMenu, SWT.SEPARATOR);
        addContextActions(contextMenu, ElogEditing.Action.SAVE,
                ElogEditing.Action.RELOAD, ElogEditing.Action.CLOSE);
        contextMenu.addListener(SWT.Show, this::updateContextMenu);
        text.setMenu(contextMenu);
    }

    private Menu contextSubmenu(String label) {
        MenuItem item = new MenuItem(contextMenu, SWT.CASCADE);
        item.setText(label);
        Menu submenu = new Menu(contextMenu);
        item.setMenu(submenu);
        return submenu;
    }

    private void addContextActions(Menu menu, ElogEditing.Action... actions) {
        for (ElogEditing.Action action : actions) {
            MenuItem item = new MenuItem(menu, SWT.PUSH);
            item.setText(action.label);
            item.setData(action);
            item.addListener(SWT.Selection, this::contextAction);
        }
    }

    private void contextAction(Event event) {
        editing.perform((ElogEditing.Action) event.widget.getData());
    }

    private void updateContextMenu(Event event) { updateContextMenu(contextMenu); }

    private void updateContextMenu(Menu menu) {
        for (MenuItem item : menu.getItems()) {
            if (item.getMenu() != null) updateContextMenu(item.getMenu());
            ElogEditing.Action action = (ElogEditing.Action) item.getData();
            if (action == null) continue;
            item.setEnabled(isUserEditable() || !action.requiresEditing());
            if (action == ElogEditing.Action.UNDO) item.setEnabled(undo.canUndo());
            else if (action == ElogEditing.Action.REDO) item.setEnabled(undo.canRedo());
            else if (action == ElogEditing.Action.RELOAD) item.setEnabled(filePath != null);
        }
    }

    @Override
    public boolean acceptsSnippets() { return isUserEditable(); }

    @Override
    public void insertSnippet(String snippet) {
        if (!isUserEditable()) return;
        undo.begin();
        try { text.insert(snippet); }
        finally { undo.end(); }
    }

    private void disposeResources(Event event) {
        saveDocumentSettings();
        if (protectedPath != null) GlobalsSharedBetweenSubapps.unprotectFile(protectedPath);
        getDisplay().timerExec(-1, analysisTimer);
        if (pendingAnalysis != null) pendingAnalysis.cancel(false);
        if (getFrameState() == FrameState.ACTIVE_FOCUS) releaseMenus();
        if (font != null) font.dispose();
        toolbar.getBarFont().dispose();
        for (Color color : colors.values()) color.dispose();
        if (contextMenu != null && !contextMenu.isDisposed()) contextMenu.dispose();
        getOwnerSubapp().onFrameClosed(this);
    }
}
