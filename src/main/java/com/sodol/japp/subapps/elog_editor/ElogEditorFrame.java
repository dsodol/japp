package com.sodol.japp.subapps.elog_editor;

import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogGrammar;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.Future;

public class ElogEditorFrame extends ContentFrame implements DS_SingleRowCfg, EditableFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static int untitledCounter;

    private enum Ink { KEYWORD, PREDICATE, COMMENT, STRING, NUMBER, OPERATOR, BRACKET, ERROR }

    @DS_ORM protected Path filePath;
    @DS_ORM protected int caretOffset;
    @DS_ORM protected int topLine;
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
        text.addListener(SWT.FocusIn, this::focusChanged);
        gutter.addPaintListener(this::paintGutter);
        addListener(SWT.Dispose, this::disposeResources);

        Composite footer = new Composite(this, SWT.NONE);
        footer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        footer.setLayout(new GridLayout(3, false));
        status = new Label(footer, SWT.NONE);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button details = new Button(footer, SWT.PUSH);
        details.setText("Syntax details");
        details.addListener(SWT.Selection, this::showDetails);
        Button reload = new Button(footer, SWT.PUSH);
        reload.setText("Reload file");
        reload.addListener(SWT.Selection, this::reloadClicked);

        createContextMenu();
        onAppConfigChanged();
        requestAnalysis();
        updateStatus();
    }

    void focusChanged(Event event) { updateMenus(); }

    void documentChanged() {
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
                + (externalChange ? "   FILE CHANGED ON DISK" : "")
                + "   " + sourceStatus + "   " + firstGrammarLine);
        status.setToolTipText((filePath == null ? getTitle() : filePath.toString()) + "\n" + grammarStatus);
    }

    private void showDetails(Event event) {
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
            boolean changed = !ElogFile.unchanged(filePath, saved);
            if (changed != externalChange) {
                externalChange = changed;
                updateStatus();
            }
        } catch (IOException ex) {
            if (!externalChange) log.warn("Cannot check Elog file {}", filePath, ex);
            externalChange = true;
            updateStatus();
        }
    }

    String delimiter() { return saved.delimiter(); }

    public boolean saveDocument() {
        return filePath == null ? saveAs() : saveTo(filePath);
    }

    public boolean saveAs() {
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

    private void reloadClicked(Event event) { reloadFromDisk(); }

    void reloadFromDisk() {
        if (filePath == null) return;
        if (dirty && !confirm("Reload file", "Discard unsaved changes to " + getTitle() + "?")) return;
        try {
            ElogFile.Contents replacement = ElogFile.read(filePath);
            int caret = text.getCaretOffset();
            int top = text.getTopIndex();
            saved = replacement;
            externalChange = false;
            undo.reset(saved.text());
            restorePosition(caret, top);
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
        if (text == null || isDisposed() || getFrameState() != FrameState.ACTIVE_FOCUS) return;
        BaseAppMenu menu = getApp().getMenu();
        getApp().setSaveHandler(getOwnerSubapp()::saveAll);
        menu.setSaveAsHandler(this::saveAs);
        boolean sourceFocus = getDisplay().getFocusControl() == text;
        menu.setUndoHandler(sourceFocus && undo.canUndo() ? undo::undo : null);
        menu.setRedoHandler(sourceFocus && undo.canRedo() ? undo::redo : null);
        menu.setCutHandler(this::cut);
        menu.setCopyHandler(this::copy);
        menu.setPasteHandler(this::paste);
        menu.setSelectAllHandler(this::selectAll);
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

    private void updateContextMenu(Event event) {
        for (MenuItem item : contextMenu.getItems()) {
            ElogEditing.Action action = (ElogEditing.Action) item.getData();
            if (action == ElogEditing.Action.UNDO) item.setEnabled(undo.canUndo());
            else if (action == ElogEditing.Action.REDO) item.setEnabled(undo.canRedo());
            else if (action == ElogEditing.Action.RELOAD) item.setEnabled(filePath != null);
        }
    }

    @Override
    public boolean acceptsSnippets() { return true; }

    @Override
    public void insertSnippet(String snippet) {
        undo.begin();
        try { text.insert(snippet); }
        finally { undo.end(); }
    }

    private void disposeResources(Event event) {
        getDisplay().timerExec(-1, analysisTimer);
        if (pendingAnalysis != null) pendingAnalysis.cancel(false);
        if (getFrameState() == FrameState.ACTIVE_FOCUS) releaseMenus();
        if (font != null) font.dispose();
        for (Color color : colors.values()) color.dispose();
        if (contextMenu != null && !contextMenu.isDisposed()) contextMenu.dispose();
        getOwnerSubapp().onFrameClosed(this);
    }
}
