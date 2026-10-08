package com.sodol.japp.subapps.default_subapp.snippets;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.PanelName;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Snippets content frame with search, CRUD operations, and snippet activation.
 *
 * <p>Snippets with a shortcut are also activated by a Display-wide KeyDown filter:
 * pressing the shortcut anywhere in the app inserts the snippet into the focused
 * editable Text/StyledText.
 */
public class SnippetsFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Static snippet target - the frame that will receive activated snippets
    private static ContentFrame snippetTarget;

    /**
     * Register a frame as the current snippet target.
     * Called by frames that accept snippets when their input gains focus.
     * @param frame The frame to receive snippets, or null to unregister
     */
    public static void registerSnippetTarget(ContentFrame frame) {
        snippetTarget = frame;
        if (frame != null) {
            log.debug("Snippet target registered: {}", frame.getClass().getSimpleName());
        } else {
            log.debug("Snippet target unregistered");
        }
    }

    /**
     * Get the current snippet target.
     * @return The registered target, or null if none
     */
    public static ContentFrame getSnippetTarget() {
        return snippetTarget;
    }

    private Text searchText;
    private Table snippetTable;
    private TableColumn contentColumn;
    private TableColumn shortcutColumn;
    private TableColumn titleColumn;
    private Button editButton;
    private Button deleteButton;

    private SnippetStore store;
    private List<Snippet> allSnippets;
    private List<Snippet> filteredSnippets;
    private boolean restoringColumns = false;
    private SnippetsFrameSettings settings;
    private Listener shortcutFilter;

    public SnippetsFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Snippets";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.RIGHT_UPPER;
    }

    @Override
    public void handleCloseRequest() {
        getApp().hide(this);  // Hide to staging instead of dispose
    }

    @Override
    public void saveInnerUISettings() {
        // Copy column widths to settings before saving
        if (contentColumn != null && !contentColumn.isDisposed()) {
            settings.setContentColumnWidth(contentColumn.getWidth());
        }
        if (shortcutColumn != null && !shortcutColumn.isDisposed()) {
            settings.setShortcutColumnWidth(shortcutColumn.getWidth());
        }
        if (titleColumn != null && !titleColumn.isDisposed()) {
            settings.setTitleColumnWidth(titleColumn.getWidth());
        }
        settings.saveCfg();
    }

    @Override
    public void createContent() {
        settings = new SnippetsFrameSettings();
        settings.loadCfg();

        log.info("Creating Snippets frame");

        store = new SnippetStore(this.getApp());
        allSnippets = store.load();
        filteredSnippets = new ArrayList<>(allSnippets);

        // Set layout on this frame (which is the composite)
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 5;
        layout.marginHeight = 5;
        setLayout(layout);

        // Header bar
        createHeader(this);

        // Search box
        createSearchBox(this);

        // Snippet table
        createSnippetTable(this);

        // Populate table
        refreshTable();

        // Snippet shortcuts work in every shell of the app, whether or not this frame is visible
        shortcutFilter = this::onShortcutKey;
        getDisplay().addFilter(SWT.KeyDown, shortcutFilter);
        addListener(SWT.Dispose, e -> getDisplay().removeFilter(SWT.KeyDown, shortcutFilter));
    }

    private void createHeader(Composite parent) {
        Composite header = new Composite(parent, SWT.NONE);
        header.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        GridLayout headerLayout = new GridLayout(6, false);
        headerLayout.marginHeight = 0;
        header.setLayout(headerLayout);

        // Title label
        Label titleLabel = new Label(header, SWT.NONE);
        titleLabel.setText("Snippets");
        titleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Edit button
        editButton = new Button(header, SWT.PUSH);
        editButton.setText("Edit");
        editButton.setEnabled(false);
        editButton.addListener(SWT.Selection, e -> editSelected());

        // Delete button
        deleteButton = new Button(header, SWT.PUSH);
        deleteButton.setText("Delete");
        deleteButton.setEnabled(false);
        deleteButton.addListener(SWT.Selection, e -> deleteSelected());

        // Sort button
        Button sortButton = new Button(header, SWT.PUSH);
        sortButton.setText("Sort");
        sortButton.addListener(SWT.Selection, e -> sortSnippets());

        // Import button
        Button importButton = new Button(header, SWT.PUSH);
        importButton.setText("Import");
        importButton.addListener(SWT.Selection, e -> importSnippets());

        // Add button
        Button addButton = new Button(header, SWT.PUSH);
        addButton.setText("Add");
        addButton.addListener(SWT.Selection, e -> addSnippet());
    }

    private void createSearchBox(Composite parent) {
        searchText = new Text(parent, SWT.BORDER | SWT.SEARCH);
        searchText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        searchText.setMessage("Search snippets...");
        searchText.addModifyListener(e -> filterTable());
    }

    private void createSnippetTable(Composite parent) {
        snippetTable = new Table(parent, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        snippetTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        snippetTable.setHeaderVisible(true);
        snippetTable.setLinesVisible(true);

        // Content column (preview)
        contentColumn = new TableColumn(snippetTable, SWT.NONE);
        contentColumn.setText("Content");

        // Shortcut column
        shortcutColumn = new TableColumn(snippetTable, SWT.NONE);
        shortcutColumn.setText("Shortcut");

        // Title column
        titleColumn = new TableColumn(snippetTable, SWT.NONE);
        titleColumn.setText("Title");

        // Selection listener - enable/disable Edit and Delete
        snippetTable.addListener(SWT.Selection, e -> {
            boolean hasSelection = snippetTable.getSelectionIndex() >= 0;
            editButton.setEnabled(hasSelection);
            deleteButton.setEnabled(hasSelection);
        });

        // Double-click activation
        snippetTable.addListener(SWT.MouseDoubleClick, e -> activateSelected());

        // Initial column sizing from settings or defaults
        snippetTable.getDisplay().asyncExec(this::restoreColumnWidths);
    }

    private void restoreColumnWidths() {
        if (snippetTable == null || snippetTable.isDisposed()) {
            return;
        }

        restoringColumns = true;
        try {
            // Use persisted widths from settings
            contentColumn.setWidth(settings.getContentColumnWidth());
            shortcutColumn.setWidth(settings.getShortcutColumnWidth());
            titleColumn.setWidth(settings.getTitleColumnWidth());
            log.trace("Restored column widths: content={}, shortcut={}, title={}",
                settings.getContentColumnWidth(), settings.getShortcutColumnWidth(), settings.getTitleColumnWidth());
        } finally {
            restoringColumns = false;
        }
    }

    private void refreshTable() {
        snippetTable.removeAll();
        for (Snippet snippet : filteredSnippets) {
            TableItem item = new TableItem(snippetTable, SWT.NONE);
            item.setText(0, snippet.getPreview());
            item.setText(1, snippet.getShortcut() != null ? snippet.getShortcut() : "");
            item.setText(2, snippet.getTitle() != null ? snippet.getTitle() : "");
        }
        editButton.setEnabled(false);
        deleteButton.setEnabled(false);
    }

    private void filterTable() {
        String search = searchText.getText();
        filteredSnippets.clear();
        for (Snippet snippet : allSnippets) {
            if (snippet.matches(search)) {
                filteredSnippets.add(snippet);
            }
        }
        refreshTable();
    }

    private void addSnippet() {
        Shell shell = getShell();
        SnippetDialog dialog = new SnippetDialog(shell, allSnippets);
        Snippet snippet = dialog.openForAdd();
        if (snippet != null) {
            allSnippets.add(snippet);
            store.save(allSnippets);
            filterTable();
            log.info("Added snippet: {}", snippet.getId());
        }
    }

    private void editSelected() {
        int index = snippetTable.getSelectionIndex();
        if (index < 0 || index >= filteredSnippets.size()) {
            return;
        }

        Snippet selected = filteredSnippets.get(index);
        Shell shell = getShell();
        SnippetDialog dialog = new SnippetDialog(shell, allSnippets);
        Snippet updated = dialog.openForEdit(selected);
        if (updated != null) {
            // Find in allSnippets and update
            for (int i = 0; i < allSnippets.size(); i++) {
                if (allSnippets.get(i).getId().equals(updated.getId())) {
                    allSnippets.set(i, updated);
                    break;
                }
            }
            store.save(allSnippets);
            filterTable();
            log.info("Edited snippet: {}", updated.getId());
        }
    }

    private void deleteSelected() {
        int index = snippetTable.getSelectionIndex();
        if (index < 0 || index >= filteredSnippets.size()) {
            return;
        }

        Snippet selected = filteredSnippets.get(index);
        Shell shell = getShell();

        MessageBox confirm = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        confirm.setText("Delete Snippet");
        confirm.setMessage("Are you sure you want to delete this snippet?");
        if (confirm.open() == SWT.YES) {
            allSnippets.removeIf(s -> s.getId().equals(selected.getId()));
            store.save(allSnippets);
            filterTable();
            log.info("Deleted snippet: {}", selected.getId());
        }
    }

    private void sortSnippets() {
        allSnippets.sort(Comparator.comparing(Snippet::getSortKey));
        store.save(allSnippets);
        filterTable();
        log.info("Sorted {} snippets", allSnippets.size());
    }

    private void importSnippets() {
        Shell shell = getShell();
        FileDialog dialog = new FileDialog(shell, SWT.OPEN);
        dialog.setText("Import Snippets");
        dialog.setFilterExtensions(new String[]{"*.json"});
        dialog.setFilterNames(new String[]{"JSON Files (*.json)"});

        String path = dialog.open();
        if (path != null) {
            List<Snippet> imported = store.importFrom(Path.of(path));

            // Skip duplicates by id
            Set<String> existingIds = new HashSet<>();
            for (Snippet s : allSnippets) {
                existingIds.add(s.getId());
            }

            int added = 0;
            for (Snippet s : imported) {
                if (!existingIds.contains(s.getId())) {
                    allSnippets.add(s);
                    added++;
                }
            }

            if (added > 0) {
                store.save(allSnippets);
                filterTable();
            }

            log.info("Imported {} snippets ({} duplicates skipped)", added, imported.size() - added);

            MessageBox info = new MessageBox(shell, SWT.ICON_INFORMATION | SWT.OK);
            info.setText("Import Complete");
            info.setMessage("Imported " + added + " snippet(s).\n" +
                (imported.size() - added) + " duplicate(s) skipped.");
            info.open();
        }
    }

    private void activateSelected() {
        int index = snippetTable.getSelectionIndex();
        if (index < 0 || index >= filteredSnippets.size()) {
            return;
        }

        Snippet selected = filteredSnippets.get(index);

        ContentFrame target = getSnippetTarget();
        if (target != null && target.acceptsSnippets()) {
            target.insertSnippet(selected.getContent());
            log.info("Snippet activated: {} -> {}", selected.getId(), target.getClass().getSimpleName());
        } else {
            log.debug("Snippet activated but no target registered: {}", selected.getId());
        }
    }

    /**
     * Display KeyDown filter. If the key combination is a snippet shortcut and the focused
     * control is an editable text, inserts the snippet and consumes the key. Otherwise the
     * key passes through untouched (this also lets SnippetDialog record shortcuts).
     */
    private void onShortcutKey(Event e) {
        String pressed = formatShortcut(e.stateMask, e.keyCode);
        if (pressed == null) {
            return;
        }
        Snippet snippet = findByShortcut(pressed);
        if (snippet == null) {
            return;
        }
        Control focus = e.display.getFocusControl();
        if (!insertIntoText(focus, snippet.getContent())) {
            log.debug("Snippet shortcut {} ignored, focus is not an editable text: {}", pressed, focus);
            return;
        }
        // doit=false stops native typing and the menu beep; SWT.None stops the widget's own listeners
        e.doit = false;
        e.type = SWT.None;
        log.info("Snippet shortcut {} -> {} ({})", pressed, snippet.getId(), focus.getClass().getSimpleName());
    }

    private Snippet findByShortcut(String shortcut) {
        for (Snippet snippet : allSnippets) {
            if (shortcut.equals(snippet.getShortcut())) {
                return snippet;
            }
        }
        return null;
    }

    /**
     * Insert text at the caret of an editable Text or StyledText, replacing the selection.
     * @return false if the control is not an editable text
     */
    private static boolean insertIntoText(Control control, String text) {
        if (control instanceof Text t && t.getEditable()) {
            t.insert(text);
            return true;
        }
        if (control instanceof StyledText st && st.getEditable()) {
            Point sel = st.getSelection();
            st.replaceTextRange(sel.x, sel.y - sel.x, text);
            st.setSelection(sel.x + text.length());
            return true;
        }
        return false;
    }

    /**
     * Canonical shortcut text such as "Alt+D", "Alt+Shift+'" or "Ctrl+Alt+F5".
     * Uses the physical key (keyCode), never the typed character, so Shift and keyboard
     * layout don't change the result. Both the key filter and SnippetDialog use this,
     * so a stored shortcut matches by plain string equality.
     * @return null if the key is a bare modifier, unsupported, or has neither Ctrl nor Alt
     */
    static String formatShortcut(int stateMask, int keyCode) {
        if ((stateMask & (SWT.CTRL | SWT.ALT)) == 0) {
            return null;
        }
        String key = keyName(keyCode);
        if (key == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if ((stateMask & SWT.CTRL) != 0) sb.append("Ctrl+");
        if ((stateMask & SWT.ALT) != 0) sb.append("Alt+");
        if ((stateMask & SWT.SHIFT) != 0) sb.append("Shift+");
        return sb.append(key).toString();
    }

    private static String keyName(int keyCode) {
        if (keyCode >= SWT.F1 && keyCode <= SWT.F12) {
            return "F" + (keyCode - SWT.F1 + 1);
        }
        if (keyCode == ' ') {
            return "Space";
        }
        if (keyCode > ' ' && keyCode < 0x7F) {
            return String.valueOf(Character.toUpperCase((char) keyCode));
        }
        return null;
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible()) {
            log.debug("Snippets frame activated");
        } else if (t.becameHidden()) {
            log.debug("Snippets frame deactivated");
        }
    }

    @Override
    public boolean acceptsSnippets() {
        return false;
    }
}
