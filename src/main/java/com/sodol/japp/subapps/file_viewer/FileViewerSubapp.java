package com.sodol.japp.subapps.file_viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Subapp managing FileViewerFrame instances.
 *
 * Handles:
 * - Double-click callback from FileBrowser2
 * - Deduplication (same file = activate existing)
 * - Restoration from persisted state
 */
public class FileViewerSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // filePath <-> FileViewerFrame
    private final Map<String, FileViewerFrame> openFrames = new HashMap<>();

    private BiPredicate<Path, Integer> fileOpenHandler;
    private MenuItem openMenuItem;

    // Settings
    private FileViewerSubappSettings subappSettings;

    public FileViewerSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        subappSettings = new FileViewerSubappSettings();
        subappSettings.loadCfg();

        // Add menu item
        createMenuItem();

        // Register double-click callback with FileBrowser2
        FileBrowser2Frame fb = this.getApp().getdefaultSubapp().getFileBrowserFrame();
            fileOpenHandler = this::handleFileOpen;
            fb.addFileOpenHandler(fileOpenHandler);
            log.debug("Registered double-click callback with FileBrowser2");

        log.debug("FileViewerSubapp initialized");
    }

    private void createMenuItem() {
        Menu fileMenu = this.getApp().getMenu().getFileMenu();

        // Insert after "New" submenu (index 1)
        openMenuItem = new MenuItem(fileMenu, SWT.PUSH, 1);
        openMenuItem.setText("Open in File &Viewer...");
        openMenuItem.addListener(SWT.Selection, e -> openFileDialog());
        log.debug("Added 'Open in File Viewer' menu item");
    }

    private void openFileDialog() {
        FileDialog dialog = new FileDialog(this.getApp().getShell(), SWT.OPEN);
        dialog.setText("Open in File Viewer");
        String selected = dialog.open();

        if (selected != null) {
            openFile(Path.of(selected));
        }
    }

    // =========================================================================
    // Double-Click Handler
    // =========================================================================

    /**
     * Handle double-click from FileBrowser2.
     * Only opens regular files (not directories).
     */
    private boolean handleFileOpen(Path path, Integer line) {
        if (path == null || !Files.isRegularFile(path)) return false;
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".dsml")) return false;
        if (name.endsWith(".elog") && hasElogEditor()) return false;
        if (!subappSettings.isOpenEnabled(extensionOf(name))) return false;
        FileViewerFrame frame = openFile(path);
        if (line > 0) frame.goToLine(line);
        return true;
    }

    /** ElogEditor lives in the elog_ide project, so it is looked up by name rather than by class. */
    private boolean hasElogEditor() {
        for (Subapp subapp : app.findSubapps(Subapp.class)) {
            if (subapp.getClass().getName().equals("com.sodol.japp.subapps.elog_editor.ElogEditorSubapp")) return true;
        }
        return false;
    }

    private static String extensionOf(String lowercaseName) {
        int dot = lowercaseName.lastIndexOf('.');
        return dot > 0 ? lowercaseName.substring(dot) : "";
    }

    // =========================================================================
    // File Opening
    // =========================================================================

    /**
     * Open a file in a FileViewer.
     * Handles deduplication.
     */
    public FileViewerFrame openFile(Path path) {
        // Check for existing frame (deduplication)
        FileViewerFrame existing = openFrames.get(path.toString());
        if (existing != null) {
            this.getApp().showAndActivateFrame(existing);
            log.debug("Activated existing viewer for: {}", path.getFileName());
            return existing;
        }

        // Create and route new frame
        FileViewerFrame frame = createFrame(path);
        app.route(frame, frame.getDefaultPanel());
        log.debug("Opened new viewer for: {}", path.getFileName());
        return frame;
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Create a new FileViewerFrame for a path.
     */
    private FileViewerFrame createFrame(Path path) {
        FileViewerFrame frame = new FileViewerFrame(this, path);
        frame.createContent();
        openFrames.put(path.toString(), frame);
        return frame;
    }

/*
    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String filePath = frameId.getSuffix();
        Path path = Path.of(filePath);

        if (!Files.exists(path)) {
            log.warn("File no longer exists, skipping restoration: {}", filePath);
            return null;
        }

        FileViewerFrame frame = new FileViewerFrame(this);
        frame.setFilePath(path);
        this.getApp().getFrameManager().register(frame);
        openFrames.put(frameId, frame);
        return frame;
    }
*/

    // =========================================================================
    // Lifecycle
    // =========================================================================

/*
    @Override
    public void onFrameClosed(ContentFrame frame) {
        openFrames.remove(((FileViewerFrame) frame).getId());
        log.debug("Removed from tracking: {}", frame.getTitle());
    }
*/

    // =========================================================================
    // Options UI
    // =========================================================================

    /**
     * Custom Options UI: a checkbox per configured extension controlling
     * whether the FileViewer opens that type, plus a field to add a new
     * extension. Changes write through to the settings model immediately;
     * onOptionsDlgApply persists them.
     */
    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        Composite panel = new Composite(parent, SWT.NONE);
        panel.setLayout(new GridLayout(2, false));

        Label heading = new Label(panel, SWT.NONE);
        heading.setText("Open these file types in the File Viewer:");
        heading.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        for (ExtensionRowCfg row : subappSettings.getOpenExtensions().values()) {
            addExtensionCheckbox(panel, row);
        }

        Label addLabel = new Label(panel, SWT.NONE);
        addLabel.setText("Add extension (e.g. .json):");

        Composite addRow = new Composite(panel, SWT.NONE);
        addRow.setLayout(new GridLayout(2, false));
        Text addText = new Text(addRow, SWT.BORDER);
        addText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button addButton = new Button(addRow, SWT.PUSH);
        addButton.setText("Add");
        addButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                String ext = normalizeExtension(addText.getText());
                if (ext.isEmpty()) return;
                Map<String, ExtensionRowCfg> map = subappSettings.getOpenExtensions();
                if (!map.containsKey(ext)) {
                    ExtensionRowCfg row = new ExtensionRowCfg(ext, true);
                    map.put(ext, row);
                    addExtensionCheckbox(panel, row);
                    panel.layout(true, true);
                }
                addText.setText("");
            }
        });

        return new CfgUI(panel) {};
    }

    private void addExtensionCheckbox(Composite panel, ExtensionRowCfg row) {
        Button checkbox = new Button(panel, SWT.CHECK);
        checkbox.setText(row.getExtension());
        checkbox.setSelection(row.isEnabled());
        checkbox.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));
        checkbox.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                row.setEnabled(checkbox.getSelection());
            }
        });
    }

    private static String normalizeExtension(String raw) {
        String ext = raw.trim().toLowerCase();
        if (ext.isEmpty()) return "";
        if (!ext.startsWith(".")) ext = "." + ext;
        return ext;
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        super.onOptionsDlgApply(cfgUI);
        subappSettings.saveCfg();
        log.debug("FileViewer extension settings saved");
    }

    public FileViewerSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            subappSettings.saveCfg();
        }
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping FileViewerSubapp");

        // Remove menu item
        if (openMenuItem != null && !openMenuItem.isDisposed()) {
            openMenuItem.dispose();
            openMenuItem = null;
        }

        // Unregister double-click callback
        if (fileOpenHandler != null) {
            FileBrowser2Frame fb = this.getApp().getdefaultSubapp().getFileBrowserFrame();
            if (fb != null) {
                fb.removeFileOpenHandler(fileOpenHandler);
            }
            fileOpenHandler = null;
        }

        // Close all frames
        for (FileViewerFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().removeFrame(frame);
        }
        openFrames.clear();

        log.info("FileViewerSubapp stopped");
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (!frameClassName.endsWith("FileViewerFrame")) {
            return null;
        }
        if (suffix == null) {
            return null;
        }
        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode != null && !filePathNode.isNull()) {
            Path path = Path.of(filePathNode.asText());
            if (!Files.exists(path)) {
                log.warn("Cannot restore FileViewer frame - file not found: {}", path);
                return null;
            }
            openFile(path);
            return openFrames.get(path.toString());
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof FileViewerFrame fvf) {
            Path path = fvf.getFilePath();
            if (path != null) {
                openFrames.remove(path.toString());
            }
            log.debug("FileViewer frame closed: {}", frame.getTitle());
        }
    }
}
