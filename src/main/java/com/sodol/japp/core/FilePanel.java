package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;

import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.sodol.japp.core.cfg.FilePathFavoritesCfg;

/**
 * Reusable file panel component with table listing, floating tree navigation,
 * and favorites. Used by FileBrowser2Frame (single panel) and FarFrame (dual panels).
 */
public class FilePanel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String PLACEHOLDER = "__PLACEHOLDER__";
    private static final long DEBOUNCE_MS = 200;

    // UI components
    private Text pathField;
    private Table fileTable;
    private TableColumn iconColumn;
    private TableColumn nameColumn;
    private TableColumn sizeColumn;
    private TableColumn modifiedColumn;

    // Floating tree panel
    private Shell treePanel;
    private SashForm treePanelSash;
    private Tree directoryTree;
    private Table favoritesTable;

    // Icons
    private Image folderIcon;
    private Image starIcon;
    private final Map<String, Image> iconCache = new HashMap<>();

    // State
    private File currentDirectory;
    private String sortColumn = "name";
    private boolean sortAscending = true;
    private boolean restoringState = false;
    private boolean active = false;
    private boolean panelActive = false;  // true when owning frame is visible

    // Theme colors (stored for per-item coloring)
    private Color bgColor;
    private Color dirColor;
    private Color fileColor;
    private Color exeColor;
    private Color archiveColor;

    // File watcher
    private WatchService watchService;
    private Thread watchThread;
    private volatile boolean watching;
    private volatile long lastChangeTime;

    // Column width calculations
    private int charWidth;
    private int rowHeight;

    // Callbacks
    private final List<Consumer<Path>> selectionChangedCallbacks = new ArrayList<>();
    private final List<Consumer<Path>> doubleClickCallbacks = new ArrayList<>();
    private final List<Consumer<Path>> directoryChangedCallbacks = new ArrayList<>();
    private final List<BiConsumer<Menu, Path>> contextMenuExtenders = new ArrayList<>();

    // Settings key prefix for persistence
    private String settingsKeyPrefix = "filePanel";

    // Owner frame for thread tracking
    private final ContentFrame ownerFrame;

    protected final App app;

    public App getApp() {
        return app;
    }

    /**
     * Get shared file path favorites from app.
     */
    private FilePathFavoritesCfg getFavorites() {
        return app.getFilePathFavorites();
    }

    /**
     * Create a FilePanel.
     * @param parent SWT parent for layout hierarchy
     * @param style SWT style
     * @param owner ContentFrame that owns this panel (for thread tracking)
     */
    public FilePanel(Composite parent, int style, ContentFrame owner, App app) {
        super(parent, style);
        this.ownerFrame = owner;
        this.app = app;
        createContent();
    }

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Navigate to a specific directory.
     */
    public void navigateTo(File directory) {
        navigateTo(directory, null);
    }

    /**
     * Navigate to a directory and optionally select a specific item.
     */
    public void navigateTo(File directory, File selectAfter) {
        navigateToDirectory(directory, selectAfter);
    }

    /**
     * Get the current directory.
     */
    public File getCurrentDirectory() {
        return currentDirectory;
    }

    /**
     * Get the currently selected file or directory.
     */
    public File getSelectedFile() {
        if (fileTable == null || fileTable.isDisposed()) return null;
        TableItem[] selection = fileTable.getSelection();
        if (selection.length > 0) {
            return (File) selection[0].getData();
        }
        return null;
    }

    /**
     * Refresh the current directory listing.
     */
    public void refresh() {
        if (currentDirectory != null) {
            navigateToDirectory(currentDirectory, null);
            log.debug("Refreshed: {}", currentDirectory.getPath());
        }
    }

    /**
     * Set whether this panel is the active/focused panel.
     * Used in dual-panel layouts to indicate which panel has focus.
     */
    public void setActive(boolean active) {
        this.active = active;
        updateActiveAppearance();
    }

    /**
     * Check if this panel is the active panel.
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Called when the owning frame becomes visible (tab selected).
     * Starts directory watching if a directory is loaded.
     */
    public void onActivated() {
        panelActive = true;
        if (currentDirectory != null) {
            startWatching(currentDirectory.toPath());
        }
        log.trace("FilePanel activated, watching: {}", currentDirectory);
    }

    /**
     * Called when the owning frame becomes hidden (tab deselected).
     * Stops directory watching to conserve resources.
     */
    public void onDeactivated() {
        panelActive = false;
        stopWatching();
        log.trace("FilePanel deactivated, watcher stopped");
    }

    /**
     * Set focus to the file table.
     */
    public void focusTable() {
        if (fileTable != null && !fileTable.isDisposed()) {
            fileTable.setFocus();
        }
    }

    /**
     * Set the settings key prefix for state persistence.
     */
    public void setSettingsKeyPrefix(String prefix) {
        this.settingsKeyPrefix = prefix;
    }

    /**
     * Set favorites persistence provider.
     * Call this before favorites panel is created.
     */
/*
    public void setFavoritesProvider(FavoritesProvider provider) {
        this.favoritesProvider = provider;
    }
*/

    // =========================================================================
    // State getters/setters for external persistence
    // =========================================================================

    /**
     * Get the current sort column name.
     */
    public String getSortColumn() {
        return sortColumn;
    }

    /**
     * Set the sort column. Does not trigger re-sort - call refresh() after.
     */
    public void setSortColumn(String sortColumn) {
        this.sortColumn = sortColumn;
    }

    /**
     * Check if sorting is ascending.
     */
    public boolean isSortAscending() {
        return sortAscending;
    }

    /**
     * Set sort direction. Does not trigger re-sort - call refresh() after.
     */
    public void setSortAscending(boolean ascending) {
        this.sortAscending = ascending;
    }

    /**
     * Get the name column width.
     */
    public int getNameColumnWidth() {
        return nameColumn != null && !nameColumn.isDisposed() ? nameColumn.getWidth() : 200;
    }

    /**
     * Set the name column width.
     */
    public void setNameColumnWidth(int width) {
        if (nameColumn != null && !nameColumn.isDisposed()) {
            nameColumn.setWidth(width);
        }
    }

    /**
     * Get the size column width.
     */
    public int getSizeColumnWidth() {
        return sizeColumn != null && !sizeColumn.isDisposed() ? sizeColumn.getWidth() : 80;
    }

    /**
     * Set the size column width.
     */
    public void setSizeColumnWidth(int width) {
        if (sizeColumn != null && !sizeColumn.isDisposed()) {
            sizeColumn.setWidth(width);
        }
    }

    /**
     * Get the modified column width.
     */
    public int getModifiedColumnWidth() {
        return modifiedColumn != null && !modifiedColumn.isDisposed() ? modifiedColumn.getWidth() : 140;
    }

    /**
     * Set the modified column width.
     */
    public void setModifiedColumnWidth(int width) {
        if (modifiedColumn != null && !modifiedColumn.isDisposed()) {
            modifiedColumn.setWidth(width);
        }
    }

    // =========================================================================
    // Callbacks
    // =========================================================================

    public void addOnSelectionChanged(Consumer<Path> callback) {
        if (callback != null) selectionChangedCallbacks.add(callback);
    }

    public void removeOnSelectionChanged(Consumer<Path> callback) {
        if (callback != null) selectionChangedCallbacks.remove(callback);
    }

    public void addOnDoubleClick(Consumer<Path> callback) {
        if (callback != null) doubleClickCallbacks.add(callback);
    }

    public void removeOnDoubleClick(Consumer<Path> callback) {
        if (callback != null) doubleClickCallbacks.remove(callback);
    }

    public void addOnDirectoryChanged(Consumer<Path> callback) {
        if (callback != null) directoryChangedCallbacks.add(callback);
    }

    public void removeOnDirectoryChanged(Consumer<Path> callback) {
        if (callback != null) directoryChangedCallbacks.remove(callback);
    }

    public void addContextMenuExtender(BiConsumer<Menu, Path> extender) {
        if (extender != null) contextMenuExtenders.add(extender);
    }

    public void removeContextMenuExtender(BiConsumer<Menu, Path> extender) {
        if (extender != null) contextMenuExtenders.remove(extender);
    }

    // =========================================================================
    // UI Creation
    // =========================================================================

    private void createContent() {
        // Calculate font metrics
        GC gc = new GC(this);
        charWidth = (int) gc.getFontMetrics().getAverageCharacterWidth();
        rowHeight = gc.getFontMetrics().getHeight();
        gc.dispose();

        // Load icons from cache
        folderIcon = app.getIconCache().get(IconCache.FOLDER);
        starIcon = app.getIconCache().get(IconCache.STAR);

        // Layout
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 2;
        setLayout(layout);

        // Path bar
        createPathBar();

        // File table
        createFileTable();

        // Context menu
        createContextMenu();

        // Dispose listener
        addDisposeListener(e -> {
            stopWatching();
            disposeIcons();
            disposeThemeColors();
            if (treePanel != null && !treePanel.isDisposed()) {
                treePanel.dispose();
            }
            log.debug("FilePanel disposed");
        });
    }

    private void createPathBar() {
        pathField = new Text(this, SWT.BORDER | SWT.READ_ONLY);
        pathField.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        pathField.addListener(SWT.MouseDown, e -> toggleTreePanel());
        pathField.addListener(SWT.Resize, e -> updatePathDisplay());
    }

    private void createFileTable() {
        fileTable = new Table(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        fileTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        fileTable.setHeaderVisible(true);
        fileTable.setLinesVisible(true);

        // Icon column (fixed width)
        iconColumn = new TableColumn(fileTable, SWT.CENTER);
        iconColumn.setText("");
        iconColumn.setWidth(rowHeight + 4);
        iconColumn.setResizable(false);

        // Name column
        nameColumn = new TableColumn(fileTable, SWT.NONE);
        nameColumn.setText("Name");
        nameColumn.setWidth(charWidth * 40);
        nameColumn.addListener(SWT.Selection, e -> sortByColumn("name"));

        // Size column
        sizeColumn = new TableColumn(fileTable, SWT.RIGHT);
        sizeColumn.setText("Size");
        sizeColumn.setWidth(charWidth * 12);
        sizeColumn.addListener(SWT.Selection, e -> sortByColumn("size"));

        // Modified column
        modifiedColumn = new TableColumn(fileTable, SWT.NONE);
        modifiedColumn.setText("Modified");
        modifiedColumn.setWidth(charWidth * 20);
        modifiedColumn.addListener(SWT.Selection, e -> sortByColumn("modified"));

        // Resize listener
        fileTable.addControlListener(new ControlAdapter() {
            @Override
            public void controlResized(ControlEvent e) {
                adjustNameColumnWidth();
            }
        });

        // Selection listener
        fileTable.addListener(SWT.Selection, e -> {
            TableItem[] selection = fileTable.getSelection();
            if (selection.length > 0) {
                File file = (File) selection[0].getData();
                if (file != null) {
                    fireSelectionChanged(file.toPath());
                }
            }
        });

        // Double-click / Enter
        fileTable.addListener(SWT.DefaultSelection, e -> handleDefaultSelection());

        // Keyboard navigation
        fileTable.addListener(SWT.KeyDown, this::handleKeyDown);
    }

    private void handleKeyDown(Event e) {
        switch (e.keyCode) {
            case SWT.BS: // Backspace
                navigateToParent();
                break;
            case SWT.ESC:
                closeTreePanel();
                break;
            case SWT.F5:
                refresh();
                break;
            case SWT.F7:
                createNewFolder();
                break;
        }
    }

    private void adjustNameColumnWidth() {
        if (restoringState || fileTable == null || fileTable.isDisposed()) {
            return;
        }

        int tableWidth = fileTable.getClientArea().width;
        int fixedWidth = iconColumn.getWidth() + sizeColumn.getWidth() + modifiedColumn.getWidth();
        int scrollBarWidth = fileTable.getVerticalBar() != null
                           && fileTable.getVerticalBar().isVisible()
                           ? fileTable.getVerticalBar().getSize().x : 0;

        int available = tableWidth - fixedWidth - scrollBarWidth - 4;
        int minWidth = charWidth * 20;

        if (available >= minWidth) {
            nameColumn.setWidth(available);
        }
    }

    private void createContextMenu() {
        Menu menu = new Menu(fileTable);
        fileTable.setMenu(menu);

        menu.addListener(SWT.Show, e -> {
            // Clear existing items
            for (MenuItem item : menu.getItems()) {
                item.dispose();
            }

            // Refresh (directory-level action, available regardless of selection)
            MenuItem refreshItem = new MenuItem(menu, SWT.PUSH);
            refreshItem.setText("Refresh");
            refreshItem.addListener(SWT.Selection, evt -> refresh());

            TableItem[] selection = fileTable.getSelection();
            if (selection.length == 0) {
                return;
            }

            new MenuItem(menu, SWT.SEPARATOR);

            File file = (File) selection[0].getData();
            if (file == null) {
                return;
            }

            Path path = file.toPath();

            // Copy Path
            MenuItem copyPath = new MenuItem(menu, SWT.PUSH);
            copyPath.setText("Copy Path");
            copyPath.addListener(SWT.Selection, evt -> copyPathToClipboard(file));

            // Copy File Name
            MenuItem copyName = new MenuItem(menu, SWT.PUSH);
            copyName.setText("Copy File Name");
            copyName.addListener(SWT.Selection, evt -> copyNameToClipboard(file));

            // Add to Favorites (directories only, not "..")
            if (file.isDirectory() && !file.getName().equals("..")) {
                MenuItem addFavorite = new MenuItem(menu, SWT.PUSH);
                addFavorite.setText("Add to Favorites");
                addFavorite.addListener(SWT.Selection, evt -> addToFavorites(file));
            }

            // Open in System
            MenuItem openInSystem = new MenuItem(menu, SWT.PUSH);
            openInSystem.setText("Open in System");
            openInSystem.addListener(SWT.Selection, evt -> openInSystem(file));

            new MenuItem(menu, SWT.SEPARATOR);

            // New Folder
            MenuItem newFolder = new MenuItem(menu, SWT.PUSH);
            newFolder.setText("New Folder...\tF7");
            newFolder.addListener(SWT.Selection, evt -> createNewFolder());

            // Rename / Delete (not for ".." entry)
            if (!file.getName().equals("..")) {
                MenuItem rename = new MenuItem(menu, SWT.PUSH);
                rename.setText("Rename...");
                rename.addListener(SWT.Selection, evt -> renameFile(file));

                MenuItem delete = new MenuItem(menu, SWT.PUSH);
                delete.setText("Delete...");
                delete.addListener(SWT.Selection, evt -> deleteFile(file));
            }

            // Context menu extenders
            if (!contextMenuExtenders.isEmpty()) {
                new MenuItem(menu, SWT.SEPARATOR);
                for (BiConsumer<Menu, Path> extender : contextMenuExtenders) {
                    try {
                        extender.accept(menu, path);
                    } catch (Exception ex) {
                        log.error("Context menu extender error: {}", ex.getMessage(), ex);
                    }
                }
            }
        });
    }

    // =========================================================================
    // Active Panel Appearance
    // =========================================================================

    private void updateActiveAppearance() {
        if (fileTable == null || fileTable.isDisposed()) return;

        // Could add visual distinction here - border color, background tint, etc.
        // For now, just log state
        log.trace("Panel active state: {}", active);
    }

    // =========================================================================
    // Directory Navigation
    // =========================================================================

    private void updatePathDisplay() {
        if (currentDirectory == null || pathField == null || pathField.isDisposed()) return;

        String fullPath = currentDirectory.getAbsolutePath();
        GC gc = new GC(pathField);
        int availableWidth = pathField.getClientArea().width - 4;
        int fullWidth = gc.textExtent(fullPath).x;

        if (fullWidth <= availableWidth || availableWidth <= 0) {
            pathField.setText(fullPath);
        } else {
            String ellipsis = "...";
            String truncated = fullPath;

            while (gc.textExtent(ellipsis + truncated).x > availableWidth && truncated.length() > 1) {
                truncated = truncated.substring(1);
            }
            pathField.setText(ellipsis + truncated);
        }
        gc.dispose();

        pathField.setToolTipText(fullPath);
    }

    private void navigateToDirectory(File dir, File selectAfter) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            return;
        }

        currentDirectory = dir;
        updatePathDisplay();

        // Start watching for file system changes (only if panel is visible)
        if (panelActive) {
            startWatching(dir.toPath());
        }

        // Clear table
        fileTable.removeAll();

        // Get files
        File[] files = dir.listFiles();
        if (files == null) {
            files = new File[0];
        }

        // Sort files
        List<File> sortedFiles = sortFiles(files);

        // Add ".." entry first if has parent
        if (dir.getParentFile() != null) {
            TableItem parentItem = new TableItem(fileTable, SWT.NONE);
            parentItem.setText(1, "..");
            parentItem.setData(dir.getParentFile());
            parentItem.setData("isParent", Boolean.TRUE);
        }

        // Add files
        for (File file : sortedFiles) {
            TableItem item = new TableItem(fileTable, SWT.NONE);
            populateTableItem(item, file);
        }

        // Select appropriate item
        if (fileTable.getItemCount() > 0) {
            int indexToSelect = 0;

            if (selectAfter != null) {
                for (int i = 0; i < fileTable.getItemCount(); i++) {
                    File itemFile = (File) fileTable.getItem(i).getData();
                    if (itemFile != null && itemFile.equals(selectAfter)) {
                        indexToSelect = i;
                        break;
                    }
                }
            }

            fileTable.setSelection(indexToSelect);
            TableItem selected = fileTable.getItem(indexToSelect);
            File selectedFile = (File) selected.getData();
            if (selectedFile != null) {
                fireSelectionChanged(selectedFile.toPath());
            }
        }

        // Notify directory changed
        fireDirectoryChanged(dir.toPath());

        log.trace("Navigated to: {}", dir.getPath());
    }

    private void populateTableItem(TableItem item, File file) {
        item.setData(file);

        // Icon
        Image icon = getIconForFile(file);
        if (icon != null) {
            item.setImage(0, icon);
        }

        // Name
        item.setText(1, file.getName());

        // Size (files only)
        if (file.isFile()) {
            item.setText(2, formatFileSize(file.length()));
        }

        // Modified date
        item.setText(3, formatDate(file.lastModified()));

        // Apply theme color if set
        Color color = getColorForFile(file);
        if (color != null) {
            item.setForeground(color);
        }
    }

    /**
     * Navigate to parent directory, selecting the folder we came from.
     */
    public void navigateToParent() {
        if (currentDirectory != null && currentDirectory.getParentFile() != null) {
            File folderWeJustLeft = currentDirectory;
            navigateToDirectory(currentDirectory.getParentFile(), folderWeJustLeft);
        }
    }

    private void handleDefaultSelection() {
        TableItem[] selection = fileTable.getSelection();
        if (selection.length == 0) {
            return;
        }

        File file = (File) selection[0].getData();
        if (file == null) {
            return;
        }

        // Check if it's ".." entry
        Boolean isParent = (Boolean) selection[0].getData("isParent");
        if (Boolean.TRUE.equals(isParent)) {
            File folderWeJustLeft = currentDirectory;
            navigateToDirectory(file, folderWeJustLeft);
            return;
        }

        // Navigate into directory
        if (file.isDirectory()) {
            navigateToDirectory(file, null);
        } else {
            // File double-click
            fireDoubleClick(file.toPath());
        }
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    /**
     * Self-contained modal text prompt. Returns the entered string, or null if
     * cancelled. (There is no shared input dialog in core/ui to reuse, and core
     * must not depend on a subapp's dialog.)
     */
    /** Small modal name prompt shared by New Folder, Rename and editors that create files here. Null on cancel. */
    public String promptForName(String title, String message, String initial) {
        Shell dlg = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        dlg.setText(title);
        dlg.setLayout(new GridLayout(1, false));

        new Label(dlg, SWT.NONE).setText(message);

        Text input = new Text(dlg, SWT.BORDER | SWT.SINGLE);
        input.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        input.setText(initial != null ? initial : "");
        // Preselect the stem only, like Explorer: typing replaces the name and keeps the extension.
        int dot = initial == null ? -1 : initial.lastIndexOf('.');
        if (dot > 0 && dot < initial.length() - 1) input.setSelection(0, dot);
        else input.selectAll();

        Composite buttonBar = new Composite(dlg, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttonBar.setLayout(new GridLayout(2, true));

        String[] result = new String[1];

        Button okBtn = new Button(buttonBar, SWT.PUSH);
        okBtn.setText("OK");
        okBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
        okBtn.addListener(SWT.Selection, e -> {
            result[0] = input.getText();
            dlg.close();
        });

        Button cancelBtn = new Button(buttonBar, SWT.PUSH);
        cancelBtn.setText("Cancel");
        cancelBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
        cancelBtn.addListener(SWT.Selection, e -> dlg.close());

        // Enter in the text field submits
        input.addListener(SWT.DefaultSelection, e -> {
            result[0] = input.getText();
            dlg.close();
        });

        dlg.setDefaultButton(okBtn);
        dlg.pack();
        if (dlg.getSize().x < 320) dlg.setSize(320, dlg.getSize().y);

        Rectangle pb = getShell().getBounds();
        Point ds = dlg.getSize();
        dlg.setLocation(pb.x + (pb.width - ds.x) / 2, pb.y + (pb.height - ds.y) / 2);

        dlg.open();
        Display display = getShell().getDisplay();
        while (!dlg.isDisposed()) {
            if (!display.readAndDispatch()) display.sleep();
        }
        return result[0];
    }

    private void createNewFolder() {
        if (currentDirectory == null) {
            return;
        }

        String folderName = promptForName("New Folder", "Enter folder name:", "New Folder");
        if (folderName == null || folderName.trim().isEmpty()) {
            return;
        }

        File newFolder = new File(currentDirectory, folderName.trim());
        if (newFolder.exists()) {
            MessageBox msg = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.OK);
            msg.setText("Folder Exists");
            msg.setMessage("A file or folder with that name already exists.");
            msg.open();
            return;
        }

        if (newFolder.mkdir()) {
            log.info("Created folder: {}", newFolder.getAbsolutePath());
            navigateToDirectory(currentDirectory, newFolder);
        } else {
            log.error("Failed to create folder: {}", newFolder.getAbsolutePath());
            MessageBox msg = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            msg.setText("Error");
            msg.setMessage("Failed to create folder.");
            msg.open();
        }
    }

    private void renameFile(File file) {
        if (file == null || currentDirectory == null) {
            return;
        }

        String newName = promptForName("Rename", "Enter new name:", file.getName());
        if (newName == null || newName.trim().isEmpty() || newName.equals(file.getName())) {
            return;
        }

        File newFile = new File(currentDirectory, newName.trim());
        if (newFile.exists()) {
            MessageBox msg = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.OK);
            msg.setText("Name Exists");
            msg.setMessage("A file or folder with that name already exists.");
            msg.open();
            return;
        }

        if (file.renameTo(newFile)) {
            log.info("Renamed '{}' to '{}'", file.getName(), newName);
            navigateToDirectory(currentDirectory, newFile);
        } else {
            log.error("Failed to rename: {}", file.getAbsolutePath());
            MessageBox msg = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            msg.setText("Error");
            msg.setMessage("Failed to rename.");
            msg.open();
        }
    }

    /**
     * Delete the selected entry, to the Recycle Bin where the platform offers one.
     *
     * <p>Folders are only removed when empty. Recursive deletion is a far larger and less
     * recoverable action than anything else on this menu, so it is deliberately not offered.
     */
    private void deleteFile(File file) {
        if (file == null || currentDirectory == null) {
            return;
        }

        // Desktop is already how this panel opens files; MOVE_TO_TRASH goes through the Windows
        // shell, so the delete stays recoverable. Fall back to a hard delete where it is missing.
        boolean toTrash = Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);

        if (file.isDirectory()) {
            String[] contents = file.list();
            if (contents == null || contents.length > 0) {
                MessageBox msg = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.OK);
                msg.setText("Folder Not Empty");
                msg.setMessage("Only empty folders can be deleted here.");
                msg.open();
                return;
            }
        }

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete");
        confirm.setMessage(toTrash
            ? "Move '" + file.getName() + "' to the Recycle Bin?"
            : "Permanently delete '" + file.getName() + "'?\nThis cannot be undone.");
        if (confirm.open() != SWT.YES) {
            return;
        }

        boolean deleted;
        try {
            deleted = toTrash ? Desktop.getDesktop().moveToTrash(file) : file.delete();
        } catch (RuntimeException ex) {
            // moveToTrash throws rather than returning false when the file has gone or is locked.
            log.error("Failed to delete {}: {}", file.getAbsolutePath(), ex.getMessage());
            deleted = false;
        }

        if (deleted) {
            log.info("Deleted{}: {}", toTrash ? " to Recycle Bin" : "", file.getAbsolutePath());
            refresh();
        } else {
            log.error("Failed to delete: {}", file.getAbsolutePath());
            MessageBox msg = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            msg.setText("Error");
            msg.setMessage("Failed to delete.");
            msg.open();
        }
    }

    private void copyPathToClipboard(File file) {
        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
            new Object[] { file.getAbsolutePath() },
            new Transfer[] { TextTransfer.getInstance() }
        );
        clipboard.dispose();
        log.debug("Copied path: {}", file.getAbsolutePath());
    }

    private void copyNameToClipboard(File file) {
        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
            new Object[] { file.getName() },
            new Transfer[] { TextTransfer.getInstance() }
        );
        clipboard.dispose();
        log.debug("Copied file name: {}", file.getName());
    }

    private void openInSystem(File file) {
        try {
            Desktop.getDesktop().open(file);
            log.debug("Opened in system: {}", file.getAbsolutePath());
        } catch (IOException ex) {
            log.error("Failed to open: {}", ex.getMessage());
        }
    }

    // =========================================================================
    // Sorting
    // =========================================================================

    private void sortByColumn(String column) {
        if (sortColumn.equals(column)) {
            sortAscending = !sortAscending;
        } else {
            sortColumn = column;
            sortAscending = true;
        }

        if (currentDirectory != null) {
            navigateToDirectory(currentDirectory, null);
        }

        log.debug("Sort by {} {}", sortColumn, sortAscending ? "ASC" : "DESC");
    }

    private List<File> sortFiles(File[] files) {
        List<File> list = new ArrayList<>(Arrays.asList(files));

        Comparator<File> columnSort;
        switch (sortColumn) {
            case "size":
                columnSort = Comparator.comparingLong(f -> f.isFile() ? f.length() : 0L);
                break;
            case "modified":
                columnSort = Comparator.comparingLong(File::lastModified);
                break;
            case "name":
            default:
                columnSort = Comparator.comparing(f -> f.getName().toLowerCase());
                break;
        }

        if (!sortAscending) {
            columnSort = columnSort.reversed();
        }

        Comparator<File> comparator = Comparator
            .comparing((File f) -> !f.isDirectory())
            .thenComparing(columnSort);

        list.sort(comparator);
        return list;
    }

    // =========================================================================
    // Floating Tree Panel
    // =========================================================================

    private void toggleTreePanel() {
        if (treePanel == null) {
            createTreePanel();
        }

        if (treePanel.isVisible()) {
            treePanel.setVisible(false);
        } else {
            Point location = pathField.toDisplay(0, pathField.getBounds().height);
            treePanel.setLocation(location);
            treePanel.setVisible(true);
            adjustFavoritesPanelSize();
            expandAndSelectCurrentDirectory();
            treePanel.setFocus();
        }
    }

    private void closeTreePanel() {
        if (treePanel != null && treePanel.isVisible()) {
            treePanel.setVisible(false);
        }
    }

    private void createTreePanel() {
        treePanel = new Shell(getShell(), SWT.TOOL | SWT.BORDER | SWT.RESIZE);

        treePanel.addListener(SWT.Close, e -> {
            e.doit = false;
            treePanel.setVisible(false);
        });

        int panelWidth = charWidth * 50;
        treePanel.setSize(panelWidth, 400);
        treePanel.setLayout(new FillLayout());

        treePanelSash = new SashForm(treePanel, SWT.VERTICAL);

        // Favorites panel
        createFavoritesPanel(treePanelSash);

        // Directory tree
        directoryTree = new Tree(treePanelSash, SWT.BORDER | SWT.SINGLE);

        // Populate roots
        for (File root : File.listRoots()) {
            TreeItem item = new TreeItem(directoryTree, SWT.NONE);
            item.setText(root.getPath());
            item.setData(root);
            item.setImage(folderIcon);
            if (root.isDirectory()) {
                addPlaceholder(item);
            }
        }

        // Expand listener
        directoryTree.addListener(SWT.Expand, e -> {
            TreeItem item = (TreeItem) e.item;
            loadTreeChildren(item);
        });

        // Selection listener
        directoryTree.addListener(SWT.Selection, e -> {
            TreeItem[] selection = directoryTree.getSelection();
            if (selection.length > 0) {
                File file = (File) selection[0].getData();
                if (file != null && file.isDirectory()) {
                    navigateToDirectory(file, null);
                    treePanel.setVisible(false);
                }
            }
        });

        // Deactivate listener
        treePanel.addListener(SWT.Deactivate, e -> {
            Point mousePos = treePanel.getDisplay().getCursorLocation();
            Point pathFieldPos = pathField.toDisplay(0, 0);
            Rectangle pathFieldBounds = new Rectangle(
                pathFieldPos.x, pathFieldPos.y,
                pathField.getBounds().width, pathField.getBounds().height
            );
            if (!pathFieldBounds.contains(mousePos)) {
                treePanel.setVisible(false);
            }
        });

        // Keyboard
        directoryTree.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                treePanel.setVisible(false);
            } else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) {
                TreeItem[] selection = directoryTree.getSelection();
                if (selection.length > 0) {
                    File file = (File) selection[0].getData();
                    if (file != null && file.isDirectory()) {
                        navigateToDirectory(file, null);
                        treePanel.setVisible(false);
                    }
                }
            }
        });

        log.debug("Tree panel created");
    }

    private void adjustFavoritesPanelSize() {
        if (treePanelSash == null || favoritesTable == null) return;

        int panelHeight = treePanel.getSize().y;
        int titleHeight = 24;
        int itemHeight = favoritesTable.getItemHeight();
        int itemCount = (getFavorites() != null) ? getFavorites().getFavoritePaths().size() : 0;

        int neededHeight = titleHeight + (itemCount * itemHeight) + 8;
        int maxHeight = panelHeight / 2;
        int favoritesHeight = Math.min(neededHeight, maxHeight);

        int treeHeight = panelHeight - favoritesHeight;
        if (treeHeight < 50) treeHeight = 50;

        treePanelSash.setWeights(new int[]{favoritesHeight, treeHeight});
    }

    private void expandAndSelectCurrentDirectory() {
        if (currentDirectory == null || directoryTree == null) return;

        Path path = currentDirectory.toPath().toAbsolutePath();
        Path root = path.getRoot();
        if (root == null) return;

        TreeItem rootItem = null;
        for (TreeItem item : directoryTree.getItems()) {
            File itemFile = (File) item.getData();
            if (itemFile != null && itemFile.toPath().equals(root)) {
                rootItem = item;
                break;
            }
        }
        if (rootItem == null) return;

        TreeItem current = rootItem;
        for (int i = 0; i < path.getNameCount(); i++) {
            loadTreeChildren(current);
            current.setExpanded(true);

            String targetName = path.getName(i).toString();
            TreeItem next = null;
            for (TreeItem child : current.getItems()) {
                File childFile = (File) child.getData();
                if (childFile != null && childFile.getName().equals(targetName)) {
                    next = child;
                    break;
                }
            }
            if (next == null) break;
            current = next;
        }

        directoryTree.setSelection(current);
        directoryTree.showSelection();
    }

    private void createFavoritesPanel(Composite parent) {
        Composite container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 2;
        container.setLayout(layout);

        // Title bar
        Composite titleBar = new Composite(container, SWT.NONE);
        titleBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        GridLayout titleLayout = new GridLayout(2, false);
        titleLayout.marginWidth = 4;
        titleLayout.marginHeight = 2;
        titleBar.setLayout(titleLayout);

        if (starIcon != null) {
            Label iconLabel = new Label(titleBar, SWT.NONE);
            iconLabel.setImage(starIcon);
        }
        Label titleLabel = new Label(titleBar, SWT.NONE);
        titleLabel.setText("Favorites");

        // Favorites table
        favoritesTable = new Table(container, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        favoritesTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        favoritesTable.setHeaderVisible(false);

        TableColumn col = new TableColumn(favoritesTable, SWT.NONE);
        col.setWidth(300);

        loadFavorites();

        // Click to navigate
        favoritesTable.addListener(SWT.Selection, e -> {
            TableItem[] sel = favoritesTable.getSelection();
            if (sel.length > 0) {
                File dir = (File) sel[0].getData();
                if (dir != null && dir.isDirectory()) {
                    navigateToDirectory(dir, null);
                    treePanel.setVisible(false);
                }
            }
        });

        // Right-click to remove
        Menu menu = new Menu(favoritesTable);
        MenuItem removeItem = new MenuItem(menu, SWT.PUSH);
        removeItem.setText("Remove from Favorites");
        removeItem.addListener(SWT.Selection, e -> removeSelectedFavorite());
        favoritesTable.setMenu(menu);

        // ESC to close
        favoritesTable.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                treePanel.setVisible(false);
            }
        });
    }

    // =========================================================================
    // Favorites Management
    // =========================================================================

    private void addToFavorites(File file) {
        FilePathFavoritesCfg favorites = getFavorites();
        if (favorites == null) return;
        String path = file.getAbsolutePath();
        if (file.isDirectory() && !favorites.containsFavorite(path)) {
            favorites.addFavorite(path);
            refreshFavoritesTable();
            log.debug("Added to favorites: {}", path);
        }
    }

    private void removeSelectedFavorite() {
        FilePathFavoritesCfg favorites = getFavorites();
        if (favoritesTable == null || favorites == null) return;
        TableItem[] sel = favoritesTable.getSelection();
        if (sel.length > 0) {
            File file = (File) sel[0].getData();
            String path = file.getAbsolutePath();
            favorites.removeFavorite(path);
            refreshFavoritesTable();
            log.debug("Removed from favorites: {}", path);
        }
    }

    private void refreshFavoritesTable() {
        if (favoritesTable == null || favoritesTable.isDisposed()) return;
        favoritesTable.removeAll();
        FilePathFavoritesCfg favorites = getFavorites();
        if (favorites == null) return;
        for (String path : favorites.getFavoritePaths()) {
            File fav = new File(path);
            if (fav.isDirectory()) {
                TableItem item = new TableItem(favoritesTable, SWT.NONE);
                item.setText(fav.getName());
                item.setImage(folderIcon);
                item.setData(fav);
            }
        }
    }

    private void loadFavorites() {
        // Favorites loaded by BaseApp on startup, just refresh table
        refreshFavoritesTable();
    }

    private void loadTreeChildren(TreeItem parent) {
        TreeItem[] existing = parent.getItems();
        if (existing.length == 1 && PLACEHOLDER.equals(existing[0].getData())) {
            existing[0].dispose();
        } else if (existing.length > 0 && !PLACEHOLDER.equals(existing[0].getData())) {
            return;
        }

        File parentFile = (File) parent.getData();
        if (parentFile == null || !parentFile.isDirectory()) {
            return;
        }

        File[] children = parentFile.listFiles();
        if (children == null) {
            return;
        }

        Arrays.sort(children, Comparator
            .comparing((File f) -> !f.isDirectory())
            .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));

        for (File child : children) {
            if (child.isDirectory()) {
                TreeItem item = new TreeItem(parent, SWT.NONE);
                item.setText(child.getName());
                item.setData(child);
                item.setImage(folderIcon);
                addPlaceholder(item);
            }
        }
    }

    private void addPlaceholder(TreeItem parent) {
        TreeItem placeholder = new TreeItem(parent, SWT.NONE);
        placeholder.setData(PLACEHOLDER);
    }

    // =========================================================================
    // Icons
    // =========================================================================

    private Image getIconForFile(File file) {
        if (file.isDirectory()) {
            return folderIcon;
        }

        String ext = getExtension(file).toLowerCase();
        if (ext.isEmpty()) {
            ext = "file";
        }

        if (!iconCache.containsKey(ext)) {
            Image icon = null;
            Program program = Program.findProgram("." + ext);
            if (program != null) {
                ImageData data = program.getImageData();
                if (data != null) {
                    icon = new Image(getDisplay(), data);
                }
            }
            iconCache.put(ext, icon);
        }

        return iconCache.get(ext);
    }

    private void disposeIcons() {
        for (Image icon : iconCache.values()) {
            if (icon != null && !icon.isDisposed()) {
                icon.dispose();
            }
        }
        iconCache.clear();
        log.debug("Icons disposed");
    }

    // =========================================================================
    // File Watcher
    // =========================================================================

    private void startWatching(Path dir) {
        stopWatching();

        try {
            watchService = FileSystems.getDefault().newWatchService();
            dir.register(watchService,
                StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_DELETE,
                StandardWatchEventKinds.ENTRY_MODIFY);

            watching = true;
            watchThread = new DSThread(ownerFrame, this::watchLoop, "FileWatcher");
            watchThread.start();

            log.trace("Started watching: {}", dir);
        } catch (IOException e) {
            log.warn("Failed to start file watcher: {}", e.getMessage());
        }
    }

    private void stopWatching() {
        watching = false;
        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException ignored) {}
            watchService = null;
        }
        if (watchThread != null) {
            watchThread.interrupt();
            watchThread = null;
        }
    }

    private void watchLoop() {
        while (watching) {
            try {
                WatchKey key = watchService.take();

                for (WatchEvent<?> event : key.pollEvents()) {
                    WatchEvent.Kind<?> kind = event.kind();

                    if (kind == StandardWatchEventKinds.OVERFLOW) {
                        // Too many events, fall back to full refresh
                        scheduleFullRefresh();
                        continue;
                    }

                    Path changedFile = (Path) event.context();
                    log.trace("File system event: {} on {}", kind.name(), changedFile);

                    scheduleUpdate(kind, changedFile);
                }
                key.reset();

            } catch (InterruptedException | ClosedWatchServiceException e) {
                break;
            }
        }
    }

    private void scheduleUpdate(WatchEvent.Kind<?> kind, Path fileName) {
        if (isDisposed()) return;

        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;

        display.asyncExec(() -> {
            if (isDisposed() || fileTable == null || fileTable.isDisposed()) return;

            File file = new File(currentDirectory, fileName.toString());

            if (kind == StandardWatchEventKinds.ENTRY_CREATE) {
                addFileToTable(file);
            } else if (kind == StandardWatchEventKinds.ENTRY_DELETE) {
                removeFileFromTable(fileName.toString());
            } else if (kind == StandardWatchEventKinds.ENTRY_MODIFY) {
                updateFileInTable(fileName.toString(), file);
            }
        });
    }

    private void scheduleFullRefresh() {
        if (isDisposed()) return;

        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;

        display.asyncExec(() -> {
            if (isDisposed()) return;
            refreshPreservingSelection();
        });
    }

    private void refreshPreservingSelection() {
        if (fileTable == null || fileTable.isDisposed()) return;

        File selectedFile = getSelectedFile();
        navigateToDirectory(currentDirectory, selectedFile);

        log.trace("Full refresh due to overflow or manual trigger");
    }

    private void addFileToTable(File file) {
        if (!file.exists()) return;

        // Check if already in table (avoid duplicates)
        for (int i = 0; i < fileTable.getItemCount(); i++) {
            File f = (File) fileTable.getItem(i).getData();
            if (f != null && f.getName().equals(file.getName())) {
                return; // Already exists
            }
        }

        // Find correct sorted position
        int insertIndex = findInsertPosition(file);

        TableItem item = new TableItem(fileTable, SWT.NONE, insertIndex);
        populateTableItem(item, file);

        log.trace("Added to table: {}", file.getName());
    }

    private int findInsertPosition(File newFile) {
        // Skip ".." entry if present
        int startIndex = 0;
        if (fileTable.getItemCount() > 0) {
            TableItem firstItem = fileTable.getItem(0);
            if (Boolean.TRUE.equals(firstItem.getData("isParent"))) {
                startIndex = 1;
            }
        }

        // Directories come before files
        boolean isNewDir = newFile.isDirectory();

        for (int i = startIndex; i < fileTable.getItemCount(); i++) {
            File existingFile = (File) fileTable.getItem(i).getData();
            if (existingFile == null) continue;

            boolean isExistingDir = existingFile.isDirectory();

            // Directories before files
            if (isNewDir && !isExistingDir) {
                return i;
            }
            if (!isNewDir && isExistingDir) {
                continue; // Keep looking past directories
            }

            // Same type - sort alphabetically (case-insensitive)
            if (newFile.getName().compareToIgnoreCase(existingFile.getName()) < 0) {
                return i;
            }
        }

        return fileTable.getItemCount(); // Add at end
    }

    private void removeFileFromTable(String fileName) {
        for (int i = 0; i < fileTable.getItemCount(); i++) {
            TableItem item = fileTable.getItem(i);
            File f = (File) item.getData();
            if (f != null && f.getName().equals(fileName)) {
                item.dispose();
                log.trace("Removed from table: {}", fileName);
                return;
            }
        }
    }

    private void updateFileInTable(String fileName, File file) {
        for (int i = 0; i < fileTable.getItemCount(); i++) {
            TableItem item = fileTable.getItem(i);
            File f = (File) item.getData();
            if (f != null && f.getName().equals(fileName)) {
                // Update the data reference
                item.setData(file);

                // Update size column (files only)
                if (file.isFile()) {
                    item.setText(2, formatFileSize(file.length()));
                }

                // Update modified date column
                item.setText(3, formatDate(file.lastModified()));

                log.trace("Updated in table: {}", fileName);
                return;
            }
        }
    }

    // =========================================================================
    // Event Firing
    // =========================================================================

    private void fireSelectionChanged(Path path) {
        for (Consumer<Path> callback : selectionChangedCallbacks) {
            try {
                callback.accept(path);
            } catch (Exception e) {
                log.error("Selection callback error: {}", e.getMessage(), e);
            }
        }
    }

    private void fireDoubleClick(Path path) {
        for (Consumer<Path> callback : doubleClickCallbacks) {
            try {
                callback.accept(path);
            } catch (Exception e) {
                log.error("Double-click callback error: {}", e.getMessage(), e);
            }
        }
    }

    private void fireDirectoryChanged(Path path) {
        for (Consumer<Path> callback : directoryChangedCallbacks) {
            try {
                callback.accept(path);
            } catch (Exception e) {
                log.error("Directory changed callback error: {}", e.getMessage(), e);
            }
        }
    }

    // =========================================================================
    // Formatting Helpers
    // =========================================================================

    private String getExtension(File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            return name.substring(dot + 1);
        }
        return "";
    }

    private String formatFileSize(long bytes) {
        DecimalFormat df = (DecimalFormat) DecimalFormat.getInstance();
        df.setMaximumFractionDigits(1);

        if (bytes >= 1_073_741_824L) {
            return df.format(bytes / 1_073_741_824.0) + " GB";
        } else if (bytes >= 1_048_576L) {
            return df.format(bytes / 1_048_576.0) + " MB";
        } else if (bytes >= 1024L) {
            return df.format(bytes / 1024.0) + " KB";
        } else {
            return bytes + " B";
        }
    }

    private String formatDate(long timestamp) {
        if (timestamp == 0) {
            return "";
        }
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(timestamp));
    }

    // =========================================================================
    // State Persistence
    // =========================================================================

    /**
     * Save panel state to settings.
     */
    public void saveState() {
/*
        if (fileTable == null || fileTable.isDisposed()) return;

        FilePanelSettings settings = new FilePanelSettings();
        settings.setPanelId(settingsKeyPrefix);
        settings.setPath(currentDirectory != null ? currentDirectory.getAbsolutePath() : "");
        settings.setSortColumn(sortColumn);
        settings.setSortAscending(sortAscending);
        settings.setNameWidth(nameColumn.getWidth());
        settings.setSizeWidth(sizeColumn.getWidth());
        settings.setDateWidth(modifiedColumn.getWidth());
        AppSettings2.save(settings);
*/
    }

    /**
     * Restore panel state from settings.
     */
    public void restoreState() {
/*
        if (fileTable == null || fileTable.isDisposed()) return;

        restoringState = true;
        try {
            FilePanelSettings settings = new FilePanelSettings();
            settings.setPanelId(settingsKeyPrefix);
            AppSettings2.load(settings);

            // Restore column widths
            if (settings.getNameWidth() > 0) nameColumn.setWidth(settings.getNameWidth());
            if (settings.getSizeWidth() > 0) sizeColumn.setWidth(settings.getSizeWidth());
            if (settings.getDateWidth() > 0) modifiedColumn.setWidth(settings.getDateWidth());

            // Restore sort state
            sortColumn = settings.getSortColumn();
            sortAscending = settings.isSortAscending();

            // Restore directory
            String savedPath = settings.getPath();
            File startDir;
            if (savedPath != null && !savedPath.isEmpty()) {
                File saved = new File(savedPath);
                startDir = saved.isDirectory() ? saved : new File(System.getProperty("user.home"));
            } else {
                startDir = new File(System.getProperty("user.home"));
            }
            navigateToDirectory(startDir, null);

            log.debug("State restored: dir={}, sort={}:{}", currentDirectory, sortColumn, sortAscending);

        } finally {
            restoringState = false;
        }
*/
    }

    /**
     * Apply a Far Manager-style color theme to the panel.
     *
     * @param background Background color as RGB int
     * @param directoryColor Color for directories
     * @param defaultFileColor Color for regular files
     * @param executableColor Color for executables (.exe, .bat, .cmd, .com)
     * @param archiveColorVal Color for archives (.zip, .rar, .7z, .tar, .gz)
     * @param showLines Whether to show grid lines between rows
     */
    public void setTheme(int background, int directoryColor, int defaultFileColor,
                         int executableColor, int archiveColorVal, boolean showLines) {
        if (isDisposed()) return;

        Display display = getDisplay();

        // Dispose old colors if they exist
        disposeThemeColors();

        // Create new colors
        bgColor = colorFromInt(display, background);
        dirColor = colorFromInt(display, directoryColor);
        fileColor = colorFromInt(display, defaultFileColor);
        exeColor = colorFromInt(display, executableColor);
        archiveColor = colorFromInt(display, archiveColorVal);

        // Apply to table
        if (fileTable != null && !fileTable.isDisposed()) {
            fileTable.setBackground(bgColor);
            fileTable.setLinesVisible(showLines);
            // Re-color all existing items
            for (TableItem item : fileTable.getItems()) {
                File file = (File) item.getData();
                if (file != null) {
                    item.setForeground(getColorForFile(file));
                }
            }
        }

        // Apply to path field
        if (pathField != null && !pathField.isDisposed()) {
            pathField.setBackground(bgColor);
            pathField.setForeground(dirColor);  // Path is always a directory
        }
    }

    private Color colorFromInt(Display display, int rgb) {
        return new Color(display,
            (rgb >> 16) & 0xFF,
            (rgb >> 8) & 0xFF,
            rgb & 0xFF);
    }

    private void disposeThemeColors() {
        if (bgColor != null && !bgColor.isDisposed()) bgColor.dispose();
        if (dirColor != null && !dirColor.isDisposed()) dirColor.dispose();
        if (fileColor != null && !fileColor.isDisposed()) fileColor.dispose();
        if (exeColor != null && !exeColor.isDisposed()) exeColor.dispose();
        if (archiveColor != null && !archiveColor.isDisposed()) archiveColor.dispose();
    }

    /**
     * Get the appropriate color for a file based on its type.
     */
    private Color getColorForFile(File file) {
        if (file.isDirectory()) {
            return dirColor;
        }

        String name = file.getName().toLowerCase();

        // Executables
        if (name.endsWith(".exe") || name.endsWith(".bat") ||
            name.endsWith(".cmd") || name.endsWith(".com") ||
            name.endsWith(".ps1") || name.endsWith(".msi")) {
            return exeColor;
        }

        // Archives
        if (name.endsWith(".zip") || name.endsWith(".rar") ||
            name.endsWith(".7z") || name.endsWith(".tar") ||
            name.endsWith(".gz") || name.endsWith(".bz2") ||
            name.endsWith(".xz") || name.endsWith(".jar")) {
            return archiveColor;
        }

        return fileColor;
    }

    /**
     * Apply a new font to this panel.
     */
    public void applyFont(Font font) {
        if (isDisposed()) return;

        if (pathField != null && !pathField.isDisposed()) {
            pathField.setFont(font);
        }
        if (fileTable != null && !fileTable.isDisposed()) {
            fileTable.setFont(font);
        }

        // Recalculate metrics
        GC gc = new GC(this);
        gc.setFont(font);
        charWidth = (int) gc.getFontMetrics().getAverageCharacterWidth();
        rowHeight = gc.getFontMetrics().getHeight();
        gc.dispose();

        if (treePanel != null && !treePanel.isDisposed() && directoryTree != null && !directoryTree.isDisposed()) {
            directoryTree.setFont(font);
        }

        layout(true, true);
    }
}
