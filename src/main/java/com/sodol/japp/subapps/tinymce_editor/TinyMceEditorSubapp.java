package com.sodol.japp.subapps.tinymce_editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.subapps.default_subapp.FileBrowser2Frame;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.shared.FileSourceView;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MessageBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

public class TinyMceEditorSubapp extends Subapp implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Directory holding the TinyMCE distribution (tinymce.min.js, editor.html,
     * editor_bridge.js, plugins, skins, ...). Served to the WebView under
     * {@code https://virtual.local/tinymce/}. Relative paths resolve against the
     * working directory; an absolute path is used as-is.
     */
    @DS_ORM
    @DS_Label("TinyMCE source directory")
    protected Path tinymceSrcDir = Path.of("data/tinymce");

    /**
     * ElogIdeWeb engine version that colours and edits Elog code blocks ({@code div.code-block}
     * with {@code data-lang="elog"}): a registered version, {@code latest} for the newest one,
     * or empty for the service's default. Used only while the ElogEditor subapp is enabled.
     */
    @DS_ORM
    @DS_Label("Elog engine for code blocks")
    protected String elogEngine = "latest";

    private final Map<Path, TinyMceEditorFrame> openFrames = new HashMap<>();

    private ToolbarButton toolbarButton;
    private MenuItem newMenuItem;
    private MenuItem openMenuItem;
    private BiPredicate<Path, Integer> fileOpenHandler;
    private BiConsumer<Menu, Path> contextMenuExtender;

    private final TinyMceTocFrame tocFrame;

    public TinyMceEditorSubapp(App app) {
        super(app);
        tocFrame = new TinyMceTocFrame(this);
    }

    public TinyMceTocFrame getTocFrame() {
        return tocFrame;
    }

    /**
     * Absolute directory of the TinyMCE distribution, resolved against the working
     * directory and normalized. Frames read assets from here.
     */
    public Path getTinymceSrcDir() {
        return getApp().getWorkingDirectory().resolve(tinymceSrcDir).normalize();
    }

    public String getElogEngine() {
        return elogEngine == null ? "" : elogEngine.strip();
    }

    @Override
    public void initSubapp() {
        loadCfg();
        createToolbarButton();
        createMenuItems();
        registerFileBrowserHandler();
        log.debug("TinyMceEditorSubapp initialized");
    }

    private void registerFileBrowserHandler() {
        fileOpenHandler = this::handleFileOpen;
        FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
        fb.addFileOpenHandler(fileOpenHandler);
        contextMenuExtender = this::addNewFileMenuItem;
        fb.addContextMenuExtender(contextMenuExtender);
        log.debug("Registered double-click callback and context menu item with FileBrowser2");
    }

    /** FileBrowser2 context menu: create a new TMC document in the browsed directory and open it. */
    private void addNewFileMenuItem(Menu menu, Path selectedPath) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText("New TMC Editor file...");
        item.addListener(SWT.Selection, e -> createNewFileInBrowser());
    }

    private void createNewFileInBrowser() {
        FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
        File dir = fb.getCurrentDirectory();
        if (dir == null) {
            log.debug("New TMC file: FileBrowser2 has no current directory");
            return;
        }

        String name = fb.promptForName("New TMC Editor file", "Enter file name:", "New Document.html");
        if (name == null || name.trim().isEmpty()) return;
        name = name.trim();
        String lower = name.toLowerCase(Locale.ROOT);
        if (!(lower.endsWith(".html") || lower.endsWith(".htm"))) {
            name += ".html";
        }

        Path path = dir.toPath().resolve(name).toAbsolutePath().normalize();
        if (Files.exists(path)) {
            MessageBox msg = new MessageBox(getApp().getShell(), SWT.ICON_WARNING | SWT.OK);
            msg.setText("File Exists");
            msg.setMessage("A file or folder with that name already exists.");
            msg.open();
            return;
        }

        try {
            Files.writeString(path, TinyMceEnvelope.wrap(""));
            log.info("Created TMC document: {}", path);
        } catch (IOException ex) {
            log.error("Failed to create TMC document: {}", path, ex);
            MessageBox msg = new MessageBox(getApp().getShell(), SWT.ICON_ERROR | SWT.OK);
            msg.setText("Error");
            msg.setMessage("Failed to create file:\n" + ex.getMessage());
            msg.open();
            return;
        }

        fb.navigateTo(dir, path.toFile());
        openFile(path);
    }

    private boolean handleFileOpen(Path path, Integer line) {
        if (path == null || !Files.isRegularFile(path)) return false;
        String name = path.getFileName().toString().toLowerCase();
        if (!(name.endsWith(".html") || name.endsWith(".htm"))) return false;
        TinyMceEditorFrame frame = openFile(path);
        if (line > 0) {
            try {
                FileSourceView.show(frame, path, line);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return true;
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
        toolbarButton = getApp().getToolbar().getSubappsSection().addButton(
                "Tmc",
                "New japp_tmc html document",
                this::createNew
        );
    }

    private void createMenuItems() {
        Menu newMenu = getApp().getMenu().getNewMenu();
        newMenuItem = new MenuItem(newMenu, SWT.PUSH);
        newMenuItem.setText("&HTML (TinyMCE)");
        newMenuItem.addListener(SWT.Selection, e -> createNew());

        Menu fileMenu = getApp().getMenu().getFileMenu();
        openMenuItem = new MenuItem(fileMenu, SWT.PUSH, 0);
        openMenuItem.setText("Open &HTML...");
        openMenuItem.addListener(SWT.Selection, e -> openFileDialog());

        // Top-level "TMC Tools" menu in the app menu bar.
        MenuItem tmcToolsItem = new MenuItem(getApp().getMenu().getMenuBar(), SWT.CASCADE);
        tmcToolsItem.setText("&TMC Tools");
        Menu tmcToolsMenu = new Menu(getApp().getShell(), SWT.DROP_DOWN);
        tmcToolsItem.setMenu(tmcToolsMenu);

        MenuItem cleanItem = new MenuItem(tmcToolsMenu, SWT.PUSH);
        cleanItem.setText("&Clean Word Artifacts");
        cleanItem.addListener(SWT.Selection, e -> cleanWordArtifactsInActiveEditor());
    }

    /** TMC Tools: scrub Word-paste artifacts (lang attrs, mso styles, Mso classes) from the active document. */
    private void cleanWordArtifactsInActiveEditor() {
        TinyMceEditorFrame editor = tocFrame.getRegisteredEditor();
        if (editor == null) {
            log.info("Clean Word Artifacts: no active TMC document");
            return;
        }
        editor.cleanWordArtifacts();
    }

    // =========================================================================
    // Frame Creation
    // =========================================================================

    public TinyMceEditorFrame createNew() {
        return createFrame(null);
    }

    private void openFileDialog() {
        FileDialog dialog = new FileDialog(getApp().getShell(), SWT.OPEN);
        dialog.setFilterNames(new String[]{"HTML Files", "All Files"});
        dialog.setFilterExtensions(new String[]{"*.html;*.htm", "*.*"});
        String result = dialog.open();
        if (result != null) {
            openFile(Path.of(result));
        }
    }

    public TinyMceEditorFrame openFile(Path path) {
        TinyMceEditorFrame existing = openFrames.get(path);
        if (existing != null) {
            if (existing.isDisposed()) {
                // Frame was disposed but not removed from map - clean up
                log.debug("Removing disposed frame from openFrames: {}", path);
                openFrames.remove(path);
            } else {
                getApp().showAndActivateFrame(existing);
                return existing;
            }
        }
        return createFrame(path);
    }

    private TinyMceEditorFrame createFrame(Path path) {
        TinyMceEditorFrame frame = new TinyMceEditorFrame(this, path);
        frame.createContent();

        if (path != null) {
            openFrames.put(path, frame);
        }

        getApp().route(frame, frame.getDefaultPanel());
        log.debug("Created TinyMCE editor frame: {}", frame);
        return frame;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (frameClassName.endsWith("TinyMceTocFrame")) {
            return tocFrame;
        }
        if (!frameClassName.endsWith("TinyMceEditorFrame")) {
            return null;
        }
        if (suffix == null) {
            return null;
        }

        JsonNode filePathNode = suffix.get("filePath");
        if (filePathNode == null || filePathNode.isNull()) {
            return null;
        }

        Path path = Path.of(filePathNode.asText());
        if (!Files.exists(path)) {
            log.warn("Cannot restore TinyMCE frame - file not found: {}", path);
            return null;
        }

        TinyMceEditorFrame frame = openFile(path);
        if (frame != null && suffix.has("scrollTop")) {
            frame.restoreScrollTop(suffix.get("scrollTop").asInt(0));
        }
        if (frame != null && suffix.has("spellcheckEnabled")) {
            frame.restoreSpellcheck(suffix.get("spellcheckEnabled").asBoolean(true));
        }
        return frame;
    }

    void onPathAssigned(TinyMceEditorFrame frame, Path path) {
        openFrames.put(path, frame);
        frame.refreshProtection();
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof TinyMceEditorFrame tmf) {
            tmf.releaseProtection();
            Path path = tmf.getFilePath();
            if (path != null) {
                openFrames.remove(path);
            }
            log.debug("TinyMCE editor frame closed: {}", frame);
        }
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "HTML (TinyMCE)";
    }

    @Override
    public void saveSubapp() {
        saveCfg();
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping TinyMceEditorSubapp");
        saveCfg();

        for (TinyMceEditorFrame frame : new ArrayList<>(openFrames.values())) {
            getApp().removeFrame(frame);
        }
        openFrames.clear();

        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            getApp().getToolbar().layout(true);
        }

        if (newMenuItem != null && !newMenuItem.isDisposed()) {
            newMenuItem.dispose();
            newMenuItem = null;
        }
        if (openMenuItem != null && !openMenuItem.isDisposed()) {
            openMenuItem.dispose();
            openMenuItem = null;
        }

        FileBrowser2Frame fb = getApp().getdefaultSubapp().getFileBrowserFrame();
        if (fileOpenHandler != null) {
            if (fb != null) {
                fb.removeFileOpenHandler(fileOpenHandler);
            }
            fileOpenHandler = null;
        }
        if (contextMenuExtender != null) {
            if (fb != null) {
                fb.removeContextMenuExtender(contextMenuExtender);
            }
            contextMenuExtender = null;
        }

        log.info("TinyMceEditorSubapp stopped");
    }
}
