package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Menu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Table-based file browser singleton frame.
 * Thin wrapper around FilePanel that integrates with the framework.
 */
public class FileBrowser2Frame extends SingletonFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String SETTINGS_PREFIX = "frame.FileBrowser2Frame";

    // Persisted via getPersistenceSuffix()
    @DS_ORM protected Path currentDirectory;
    @DS_ORM protected String selectedFileName;

    private FilePanel filePanel;
    private final List<BiPredicate<Path, Integer>> fileOpenHandlers = new ArrayList<>();

    public FileBrowser2Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    // =========================================================================
    // ContentFrame interface
    // =========================================================================

    // getId() not overridden - returns null (singleton, no distinguishing id needed)

    @Override
    public String getTitle() {
        return "FileBrowser2";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.LEFT_UPPER;
    }

    @Override
    public void saveInnerUISettings() {
/*
        if (filePanel != null) {
            // Copy current state from FilePanel to settings
            File dir = filePanel.getCurrentDirectory();
            if (dir != null) {
                settings.setCurrentDirectory(dir.getAbsolutePath());
            }
            settings.setSortColumn(filePanel.getSortColumn());
            settings.setSortAscending(filePanel.isSortAscending());
            settings.setNameColumnWidth(filePanel.getNameColumnWidth());
            settings.setSizeColumnWidth(filePanel.getSizeColumnWidth());
            settings.setModifiedColumnWidth(filePanel.getModifiedColumnWidth());
        }
        AppSettings2.save(settings);
*/
    }

    private boolean initialized = false;

    @Override
    public void createContent() {

        setLayout(new FillLayout());

        filePanel = new FilePanel(this, SWT.NONE, this, getApp());
        filePanel.setSettingsKeyPrefix(SETTINGS_PREFIX);
        filePanel.addOnDoubleClick(path -> openFile(path, 0));

        // Track directory and selection changes for persistence
        filePanel.addOnDirectoryChanged(path -> {
            if (path != null) {
                this.currentDirectory = path;
            }
        });

        filePanel.addOnSelectionChanged(path -> {
            if (path != null) {
                this.selectedFileName = path.getFileName().toString();
            } else {
                this.selectedFileName = null;
            }
        });

        log.debug("FileBrowser2Frame created");
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.isVisible()) {
            log.trace("FileBrowser2Frame visible");
            if (filePanel != null) {
                // Navigate on first activation
                if (!initialized) {
                    initialized = true;
                    File dir = null;
                    if (currentDirectory != null) {
                        dir = currentDirectory.toFile();
                    }
                    if (dir == null || !dir.isDirectory()) {
                        dir = new File(System.getProperty("user.home"));
                    }
                    File selectFile = (selectedFileName != null && currentDirectory != null)
                        ? currentDirectory.resolve(selectedFileName).toFile()
                        : null;
                    filePanel.navigateTo(dir, selectFile);
                }
                filePanel.onActivated();
            }
        } else {
            log.trace("FileBrowser2Frame hidden");
            if (filePanel != null) {
                filePanel.onDeactivated();
            }
        }

        if (t.gainedFocus() && filePanel != null) {
            filePanel.focusTable();
        }
    }

    @Override
    public void onAppConfigChanged() {
        if (isDisposed()) return;
        if (filePanel != null) {
            filePanel.applyFont(getApp().createFont());
        }
    }

    // =========================================================================
    // Public API (delegated to FilePanel)
    // =========================================================================

    /**
     * Navigate to a specific directory.
     */
    public void navigateTo(File directory) {
        if (filePanel != null) {
            filePanel.navigateTo(directory);
        }
    }

    /**
     * Get the current directory.
     */
    public File getCurrentDirectory() {
        return filePanel != null ? filePanel.getCurrentDirectory() : null;
    }

    /**
     * Get the currently selected file, or null if none.
     */
    public File getSelectedFile() {
        return filePanel != null ? filePanel.getSelectedFile() : null;
    }

    /**
     * Refresh the current directory listing.
     */
    public void refresh() {
        if (filePanel != null) {
            filePanel.refresh();
        }
    }

    // =========================================================================
    // Callback registration (delegated to FilePanel)
    // =========================================================================

    /** Editors return true when they handle the file. Line 0 means the normal saved position. */
    public void addFileOpenHandler(BiPredicate<Path, Integer> handler) {
        fileOpenHandlers.add(handler);
    }

    public void removeFileOpenHandler(BiPredicate<Path, Integer> handler) {
        fileOpenHandlers.remove(handler);
    }

    /** Same registered editors and extension settings as a file double-click; lines are 1-based. */
    public boolean openFile(Path path, int line) {
        if (line < 0) throw new IllegalArgumentException("Line must be zero or positive.");
        if (path == null || !Files.isRegularFile(path)) return false;
        path = path.toAbsolutePath().normalize();
        boolean opened = false;
        RuntimeException failure = null;
        for (BiPredicate<Path, Integer> handler : List.copyOf(fileOpenHandlers)) {
            try {
                opened |= handler.test(path, line);
            } catch (RuntimeException ex) {
                log.warn("Registered editor could not open {}:{}", path, line, ex);
                if (failure == null) failure = ex;
            }
        }
        if (!opened && failure != null) throw failure;
        return opened;
    }

    /**
     * Add a callback for file selection change events.
     */
    public void addOnSelectionChanged(Consumer<Path> callback) {
        if (filePanel != null) {
            filePanel.addOnSelectionChanged(callback);
        }
    }

    /**
     * Remove a selection-changed callback.
     */
    public void removeOnSelectionChanged(Consumer<Path> callback) {
        if (filePanel != null) {
            filePanel.removeOnSelectionChanged(callback);
        }
    }

    /**
     * Add a context menu extender.
     */
    public void addContextMenuExtender(BiConsumer<Menu, Path> extender) {
        if (filePanel != null) {
            filePanel.addContextMenuExtender(extender);
        }
    }

    /**
     * Remove a context menu extender.
     */
    public void removeContextMenuExtender(BiConsumer<Menu, Path> extender) {
        if (filePanel != null) {
            filePanel.removeContextMenuExtender(extender);
        }
    }
}
