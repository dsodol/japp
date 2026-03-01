package com.sodol.japp.apps;

import com.sodol.infra.windows.Comdlg32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.snippets_app.BaseApp_Win32_Foundation;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.snippets_app.OptionsDialog;
import com.sodol.japp.snippets_app.SnippetEditDialog;
import com.sodol.japp.snippets_app.SnippetsAppSettings;
import com.sodol.japp.subapps.default_subapp.snippets.Snippet;
import com.sodol.japp.subapps.default_subapp.snippets.SnippetStore;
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
 * Snippet text injector app. Pure Win32 via FFM — no SWT.
 * <p>
 * Creates a WS_EX_NOACTIVATE window that never steals focus.
 * Double-clicking a snippet sends its text as keystrokes via SendInput
 * to whatever application currently has focus.
 */
public class SnippetsApp extends BaseApp_Win32_Foundation implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Control IDs
    private static final int ID_SEARCH = 100;
    private static final int ID_BTN_EDIT = 101;
    private static final int ID_BTN_DELETE = 102;
    private static final int ID_BTN_SORT = 103;
    private static final int ID_BTN_IMPORT = 104;
    private static final int ID_BTN_ADD = 105;
    private static final int ID_LISTVIEW = 106;

    // Layout metrics (computed from font in onWindowCreated)
    private int margin;
    private int searchHeight;
    private int buttonHeight;
    private int buttonWidth;
    private int buttonGap;

    // Child control handles
    private long hSearch;
    private long hBtnEdit;
    private long hBtnDelete;
    private long hBtnSort;
    private long hBtnImport;
    private long hBtnAdd;
    private long hListView;

    // Data
    private SnippetStore store;
    private List<Snippet> allSnippets;
    private List<Snippet> filteredSnippets;
    private SnippetsAppSettings settings;

    // ── Entry point ─────────────────────────────────────────────

    public static void main(String[] args) {
        new SnippetsApp().run(args);
    }

    // ── Window configuration ────────────────────────────────────

    @Override
    protected int getWindowExStyle() {
        return User32.WS_EX_NOACTIVATE | User32.WS_EX_TOOLWINDOW | User32.WS_EX_TOPMOST;
    }

    @Override
    protected int getWindowClassStyle() {
        return User32.CS_DBLCLKS;
    }

    // ── Lifecycle ───────────────────────────────────────────────

    @Override
    protected void onWindowCreated() {
        // Load settings
        settings = new SnippetsAppSettings();
        settings.loadCfg();

        // Load snippets
        Path snippetsFile = Path.of(getCloudStoragePath()).resolve("ds_snippets.json");
        store = new SnippetStore(snippetsFile);
        allSnippets = store.load();
        filteredSnippets = new ArrayList<>(allSnippets);
        log.info("Loaded {} snippets", allSnippets.size());

        long parent = getHwnd();
        long font = getDefaultFont();

        // Derive all layout metrics from the font
        int fontH = User32.GetFontHeight(font);
        margin = fontH / 3;
        searchHeight = fontH + 6;
        buttonHeight = fontH + 8;
        buttonWidth = fontH * 4;
        buttonGap = fontH / 5;

        int childStyle = User32.WS_CHILD | User32.WS_VISIBLE;

        // Search box
        hSearch = User32.CreateChildControl("EDIT", "",
                childStyle | User32.WS_BORDER | User32.ES_AUTOHSCROLL,
                0, 0, 0, 0, 0, parent, ID_SEARCH);
        User32.SetFont(hSearch, font);

        // Buttons
        hBtnEdit = createButton("Edit", ID_BTN_EDIT, parent, font);
        hBtnDelete = createButton("Delete", ID_BTN_DELETE, parent, font);
        hBtnSort = createButton("Sort", ID_BTN_SORT, parent, font);
        hBtnImport = createButton("Import", ID_BTN_IMPORT, parent, font);
        hBtnAdd = createButton("Add", ID_BTN_ADD, parent, font);

        // ListView
        hListView = User32.CreateChildControl("SysListView32", "",
                childStyle | User32.WS_BORDER |
                        User32.LVS_REPORT | User32.LVS_SINGLESEL | User32.LVS_SHOWSELALWAYS,
                0, 0, 0, 0, 0, parent, ID_LISTVIEW);
        User32.SetFont(hListView, font);

        // Extended ListView styles
        int lvExStyle = User32.LVS_EX_FULLROWSELECT | User32.LVS_EX_GRIDLINES;
        User32.ListView_SetExtendedStyle(hListView, lvExStyle, lvExStyle);

        // Columns
        User32.ListView_InsertColumn(hListView, 0, "Content", settings.getContentColumnWidth());
        User32.ListView_InsertColumn(hListView, 1, "Title", settings.getTitleColumnWidth());

        // Populate
        refreshListView();

        // Edit/Delete disabled initially
        User32.EnableWindow(hBtnEdit, false);
        User32.EnableWindow(hBtnDelete, false);

        // Force initial layout
        int[] client = User32.GetClientRect(getHwnd());
        if (client != null) {
            onSize(client[2], client[3]);
        }
    }

    private long createButton(String text, int id, long parent, long font) {
        long btn = User32.CreateChildControl("BUTTON", text,
                User32.WS_CHILD | User32.WS_VISIBLE | User32.WS_TABSTOP,
                0, 0, 0, buttonWidth, buttonHeight, parent, id);
        User32.SetFont(btn, font);
        return btn;
    }

    // ── Layout ──────────────────────────────────────────────────

    @Override
    protected void onSize(int width, int height) {
        if (hSearch == 0) return; // Not yet created

        int y = margin;

        // Search box: full width
        User32.MoveWindow(hSearch, margin, y, width - margin * 2, searchHeight, true);
        y += searchHeight + margin;

        // Button bar
        int bx = margin;
        User32.MoveWindow(hBtnEdit, bx, y, buttonWidth, buttonHeight, true);
        bx += buttonWidth + buttonGap;
        User32.MoveWindow(hBtnDelete, bx, y, buttonWidth, buttonHeight, true);
        bx += buttonWidth + buttonGap;
        User32.MoveWindow(hBtnSort, bx, y, buttonWidth, buttonHeight, true);
        bx += buttonWidth + buttonGap;
        User32.MoveWindow(hBtnImport, bx, y, buttonWidth, buttonHeight, true);
        bx += buttonWidth + buttonGap;
        User32.MoveWindow(hBtnAdd, bx, y, buttonWidth, buttonHeight, true);
        y += buttonHeight + margin;

        // ListView: fill remaining space
        int lvHeight = height - y - margin;
        if (lvHeight < 10) lvHeight = 10;
        User32.MoveWindow(hListView, margin, y, width - margin * 2, lvHeight, true);
    }

    // ── Message handling ────────────────────────────────────────

    @Override
    protected long onMessage(long hWnd, int msg, long wParam, long lParam) {
        if (msg == User32.WM_MOUSEACTIVATE) {
            return User32.MA_NOACTIVATE;
        }
        return super.onMessage(hWnd, msg, wParam, lParam);
    }

    @Override
    protected void onCommand(int id, int notifyCode, long controlHwnd) {
        // Search box text changed
        if (id == ID_SEARCH && notifyCode == User32.EN_CHANGE) {
            filterSnippets();
            return;
        }

        // Button clicks (BN_CLICKED = 0)
        if (notifyCode == User32.BN_CLICKED) {
            switch (id) {
                case ID_BTN_ADD -> addSnippet();
                case ID_BTN_EDIT -> editSelected();
                case ID_BTN_DELETE -> deleteSelected();
                case ID_BTN_SORT -> sortSnippets();
                case ID_BTN_IMPORT -> importSnippets();
            }
        }
    }

    @Override
    protected void onNotify(int id, long nmhdrPtr) {
        if (id != ID_LISTVIEW) return;

        int code = User32.NMHDR_GetCode(nmhdrPtr);

        switch (code) {
            case User32.NM_DBLCLK:
                activateSelected();
                break;

            case User32.LVN_ITEMCHANGED:
                updateButtonState();
                break;

            case User32.HDN_ENDTRACKW:
                // Column resize finished — save widths
                saveColumnWidths();
                break;
        }
    }

    @Override
    protected void onClose() {
        saveColumnWidths();
        super.onClose();
    }

    @Override
    protected void openGeneralOptions() {
        new OptionsDialog(this).open();
    }

    @Override
    protected void onFontChanged() {
        long font = getDefaultFont();

        // Recalculate layout metrics
        int fontH = User32.GetFontHeight(font);
        margin = fontH / 3;
        searchHeight = fontH + 6;
        buttonHeight = fontH + 8;
        buttonWidth = fontH * 4;
        buttonGap = fontH / 5;

        // Apply font to all controls
        User32.SetFont(hSearch, font);
        User32.SetFont(hBtnEdit, font);
        User32.SetFont(hBtnDelete, font);
        User32.SetFont(hBtnSort, font);
        User32.SetFont(hBtnImport, font);
        User32.SetFont(hBtnAdd, font);
        User32.SetFont(hListView, font);

        // Re-layout
        int[] client = User32.GetClientRect(getHwnd());
        if (client != null) {
            onSize(client[2], client[3]);
        }

        // Repaint
        User32.InvalidateRect(getHwnd(), true);
    }

    // ── ListView operations ─────────────────────────────────────

    private void refreshListView() {
        User32.ListView_DeleteAllItems(hListView);
        for (int i = 0; i < filteredSnippets.size(); i++) {
            Snippet s = filteredSnippets.get(i);
            User32.ListView_InsertItem(hListView, i, s.getPreview());
            String title = s.getTitle();
            User32.ListView_SetItemText(hListView, i, 1, title != null ? title : "");
        }
        updateButtonState();
    }

    private void filterSnippets() {
        String search = User32.GetWindowText(hSearch);
        filteredSnippets.clear();
        for (Snippet s : allSnippets) {
            if (s.matches(search)) {
                filteredSnippets.add(s);
            }
        }
        refreshListView();
    }

    private void updateButtonState() {
        boolean hasSelection = User32.ListView_GetSelectedIndex(hListView) >= 0;
        User32.EnableWindow(hBtnEdit, hasSelection);
        User32.EnableWindow(hBtnDelete, hasSelection);
    }

    private void saveColumnWidths() {
        if (hListView == 0) return;
        settings.setContentColumnWidth(User32.ListView_GetColumnWidth(hListView, 0));
        settings.setTitleColumnWidth(User32.ListView_GetColumnWidth(hListView, 1));
        settings.saveCfg();
    }

    // ── Snippet actions ─────────────────────────────────────────

    private void activateSelected() {
        int index = User32.ListView_GetSelectedIndex(hListView);
        if (index < 0 || index >= filteredSnippets.size()) return;

        Snippet snippet = filteredSnippets.get(index);
        String text = snippet.getContent();
        log.info("Sending snippet: {}", snippet.getPreview());
        int sent = User32.SendUnicodeString(text);
        log.info("SendInput: {} events sent", sent);
        User32.SetWindowText(getHwnd(), "Sent: " + snippet.getPreview());
    }

    private void addSnippet() {
        SnippetEditDialog dialog = new SnippetEditDialog(getHwnd(), getDefaultFont());
        Snippet result = dialog.openForAdd();
        if (result != null) {
            allSnippets.add(result);
            store.save(allSnippets);
            filterSnippets();
            log.info("Added snippet: {}", result.getId());
        }
    }

    private void editSelected() {
        int index = User32.ListView_GetSelectedIndex(hListView);
        if (index < 0 || index >= filteredSnippets.size()) return;

        Snippet selected = filteredSnippets.get(index);
        SnippetEditDialog dialog = new SnippetEditDialog(getHwnd(), getDefaultFont());
        Snippet result = dialog.openForEdit(selected);
        if (result != null) {
            for (int i = 0; i < allSnippets.size(); i++) {
                if (allSnippets.get(i).getId().equals(result.getId())) {
                    allSnippets.set(i, result);
                    break;
                }
            }
            store.save(allSnippets);
            filterSnippets();
            log.info("Edited snippet: {}", result.getId());
        }
    }

    private void deleteSelected() {
        int index = User32.ListView_GetSelectedIndex(hListView);
        if (index < 0 || index >= filteredSnippets.size()) return;

        Snippet selected = filteredSnippets.get(index);
        int answer = User32.MessageBoxYesNo(getHwnd(),
                "Delete Snippet",
                "Are you sure you want to delete this snippet?");
        if (answer == 6) { // IDYES = 6
            allSnippets.removeIf(s -> s.getId().equals(selected.getId()));
            store.save(allSnippets);
            filterSnippets();
            log.info("Deleted snippet: {}", selected.getId());
        }
    }

    private void sortSnippets() {
        allSnippets.sort(Comparator.comparing(Snippet::getSortKey));
        store.save(allSnippets);
        filterSnippets();
        log.info("Sorted {} snippets", allSnippets.size());
    }

    private void importSnippets() {
        String path = Comdlg32.GetOpenFileName(getHwnd(), "Import Snippets",
                "JSON Files\0*.json\0All Files\0*.*\0");
        if (path == null) return;

        List<Snippet> imported = store.importFrom(Path.of(path));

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
            filterSnippets();
        }

        log.info("Imported {} snippets ({} duplicates skipped)", added, imported.size() - added);
        User32.MessageBox("Import Complete",
                "Imported " + added + " snippet(s).\n" +
                        (imported.size() - added) + " duplicate(s) skipped.",
                User32.MB_OK);
    }
}
