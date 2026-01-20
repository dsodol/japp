package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.ui.FavoritesProvider;
import com.sodol.dscw.ui.FilePanel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Menu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Table-based file browser singleton frame.
 * Thin wrapper around FilePanel that integrates with the framework.
 */
public class FileBrowser2Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String SETTINGS_PREFIX = "frame.FileBrowser2Frame";

    private FilePanel filePanel;
    private FileBrowser2FrameSettings settings;

    public FileBrowser2Frame(Subapp owner) {
        super(owner);
    }

    // =========================================================================
    // ContentFrame interface
    // =========================================================================

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, FileBrowser2Frame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "FileBrowser2";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.LEFT_UPPER;
    }

    @Override
    public boolean getDefaultPinned() {
        return false;
    }

    @Override
    public void saveInnerUISettings() {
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
    }

    private boolean initialized = false;

    @Override
    public void createContent() {
        settings = AppSettings2.load(new FileBrowser2FrameSettings());
        settings.validateDirectory();

        setLayout(new FillLayout());

        filePanel = new FilePanel(this, SWT.NONE, this, getApp());
        filePanel.setSettingsKeyPrefix(SETTINGS_PREFIX);

        // Set favorites persistence provider (shared via DefaultSubapp)
        DefaultSubapp subapp = (DefaultSubapp) ownerSubapp;
        FavoritesSettings favSettings = subapp.getFavoritesSettings();
        filePanel.setFavoritesProvider(new FavoritesProvider() {
            @Override
            public String getFavorites() { return favSettings.getFavorites(); }
            @Override
            public void setFavorites(String favorites) { favSettings.setFavorites(favorites); }
        });

        // Hook up to FrameManager for QuickView integration
        filePanel.addOnSelectionChanged(path -> {
            this.getApp().notifyFileSelected(path);
        });

        // Apply sort and column settings (but don't navigate yet - wait until visible)
        filePanel.setSortColumn(settings.getSortColumn());
        filePanel.setSortAscending(settings.isSortAscending());
        filePanel.setNameColumnWidth(settings.getNameColumnWidth());
        filePanel.setSizeColumnWidth(settings.getSizeColumnWidth());
        filePanel.setModifiedColumnWidth(settings.getModifiedColumnWidth());

        log.debug("FileBrowser2Frame created");
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.trace("FileBrowser2Frame activated");
            if (filePanel != null) {
                // Navigate on first activation
                if (!initialized) {
                    initialized = true;
                    String dirPath = settings.getCurrentDirectory();
                    File dir = new File(dirPath);
                    if (dir.isDirectory()) {
                        filePanel.navigateTo(dir);
                    } else {
                        filePanel.navigateTo(new File(System.getProperty("user.home")));
                    }
                }
                filePanel.onActivated();
                filePanel.focusTable();
            }
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.trace("FileBrowser2Frame deactivated");
            if (filePanel != null) {
                filePanel.onDeactivated();
            }
        }
    }

    @Override
    public void onGlobalFontChanged(Font font) {
        if (isDisposed()) return;
        if (filePanel != null) {
            filePanel.applyFont(font);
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

    /**
     * Add a callback for file double-click events.
     */
    public void addOnDoubleClick(Consumer<Path> callback) {
        if (filePanel != null) {
            filePanel.addOnDoubleClick(callback);
        }
    }

    /**
     * Remove a double-click callback.
     */
    public void removeOnDoubleClick(Consumer<Path> callback) {
        if (filePanel != null) {
            filePanel.removeOnDoubleClick(callback);
        }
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
