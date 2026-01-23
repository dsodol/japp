package com.sodol.japp.subapps.versioner_control_center;

import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import com.sodol.japp.versioner.shared.DirEntry;
import com.sodol.japp.versioner.shared.FileInfo;
import com.sodol.japp.versioner.shared.FileRoot;
import com.sodol.japp.versioner.shared.FileVersion;
import com.sodol.japp.versioner.shared.TreeResponse;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Frame for the Versioner Control Center.
 * Tree-based DB explorer with context-sensitive detail panel.
 */
public class VersionerControlCenterFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Tree node types stored in TreeItem.setData()
    private static final String DATA_TYPE = "type";
    private static final String DATA_OBJECT = "object";
    private static final String TYPE_ROOT = "root";
    private static final String TYPE_DIR = "dir";
    private static final String TYPE_FILE = "file";

    private final VersionerControlCenterSubapp subapp;

    // UI components - top
    private Label statusLabel;
    private Button connectButton;
    private Button disconnectButton;
    private Button showDeletedCheckbox;

    // UI components - main area
    private SashForm sashForm;
    private Tree tree;
    private Composite detailPanel;
    private StackLayout detailStackLayout;

    // Detail panels
    private Composite emptyPanel;
    private Composite rootDetailPanel;
    private Composite dirDetailPanel;
    private Composite fileDetailPanel;

    // Root detail components
    private Label rootNameValue;
    private Label rootDescValue;
    private Label rootIgnoreValue;
    private Label rootCreatedValue;
    private Button editRootButton;
    private Button deleteRootButton;
    private Button addDirButtonRoot;

    // Dir detail components
    private Label dirPathValue;
    private Label dirCreatedValue;
    private Button addDirButton;
    private Button renameDirButton;
    private Button uploadFileButton;
    private Button deleteDirButton;

    // File detail components
    private Label fileNameLabel;
    private DSTable<FileVersion> versionsTable;
    private List<FileVersion> versions = new ArrayList<>();
    private Button downloadButton;
    private Button deleteFileButton;

    // UI components - bottom
    private Button addRootButton;
    private Label errorLabel;

    // Data
    private List<FileRoot> roots = new ArrayList<>();
    private Map<Integer, TreeResponse> treeCache = new HashMap<>();

    // Colors
    private Color connectedColor;
    private Color connectingColor;
    private Color disconnectedColor;
    private Color deletedColor;

    // Version table columns
    private enum VersionColumn { NUM, MODIFIED, SIZE, MACHINE }

    public VersionerControlCenterFrame(VersionerControlCenterSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "Versioner Control";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        Display display = getDisplay();
        connectedColor = new Color(display, 0, 128, 0);
        connectingColor = new Color(display, 200, 150, 0);
        disconnectedColor = new Color(display, 180, 0, 0);
        deletedColor = new Color(display, 128, 128, 128);

        createStatusRow();
        createShowDeletedRow();
        createMainArea();
        createBottomRow();

        updateStatus();

        addListener(SWT.Dispose, e -> disposeColors());
    }

    private void createStatusRow() {
        Composite statusRow = new Composite(this, SWT.NONE);
        statusRow.setLayout(new GridLayout(4, false));
        statusRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label statusPrefix = new Label(statusRow, SWT.NONE);
        statusPrefix.setText("Status:");

        statusLabel = new Label(statusRow, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        connectButton = new Button(statusRow, SWT.PUSH);
        connectButton.setText("Connect");
        connectButton.addListener(SWT.Selection, e -> onConnect());

        disconnectButton = new Button(statusRow, SWT.PUSH);
        disconnectButton.setText("Disconnect");
        disconnectButton.addListener(SWT.Selection, e -> onDisconnect());
    }

    private void createShowDeletedRow() {
        Composite row = new Composite(this, SWT.NONE);
        row.setLayout(new GridLayout(1, false));
        row.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        showDeletedCheckbox = new Button(row, SWT.CHECK);
        showDeletedCheckbox.setText("Show deleted items");
        showDeletedCheckbox.addListener(SWT.Selection, e -> onShowDeletedChanged());
    }

    private void createMainArea() {
        sashForm = new SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left pane: Tree
        tree = new Tree(sashForm, SWT.BORDER | SWT.SINGLE);
        tree.addListener(SWT.Selection, e -> onTreeSelection());
        tree.addListener(SWT.Expand, e -> onTreeExpand((TreeItem) e.item));

        // Right pane: Detail panel with stack layout
        detailPanel = new Composite(sashForm, SWT.BORDER);
        detailStackLayout = new StackLayout();
        detailPanel.setLayout(detailStackLayout);

        createDetailPanels();

        detailStackLayout.topControl = emptyPanel;

        sashForm.setWeights(new int[]{40, 60});
    }

    private void createDetailPanels() {
        // Empty panel
        emptyPanel = new Composite(detailPanel, SWT.NONE);
        emptyPanel.setLayout(new GridLayout(1, false));
        Label emptyLabel = new Label(emptyPanel, SWT.NONE);
        emptyLabel.setText("Select an item in the tree");
        emptyLabel.setForeground(getDisplay().getSystemColor(SWT.COLOR_GRAY));

        // Root detail panel
        createRootDetailPanel();

        // Dir detail panel
        createDirDetailPanel();

        // File detail panel
        createFileDetailPanel();
    }

    private void createRootDetailPanel() {
        rootDetailPanel = new Composite(detailPanel, SWT.NONE);
        rootDetailPanel.setLayout(new GridLayout(2, false));

        Label titleLabel = new Label(rootDetailPanel, SWT.NONE);
        titleLabel.setText("Root Properties");
        titleLabel.setFont(getApp().createFont(getDisplay(), "Segoe UI", 11, SWT.BOLD));
        GridData titleGd = new GridData(SWT.LEFT, SWT.CENTER, true, false, 2, 1);
        titleLabel.setLayoutData(titleGd);

        new Label(rootDetailPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
                .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        new Label(rootDetailPanel, SWT.NONE).setText("Name:");
        rootNameValue = new Label(rootDetailPanel, SWT.NONE);
        rootNameValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(rootDetailPanel, SWT.NONE).setText("Description:");
        rootDescValue = new Label(rootDetailPanel, SWT.WRAP);
        rootDescValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(rootDetailPanel, SWT.NONE).setText("Ignore:");
        rootIgnoreValue = new Label(rootDetailPanel, SWT.WRAP);
        rootIgnoreValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(rootDetailPanel, SWT.NONE).setText("Created:");
        rootCreatedValue = new Label(rootDetailPanel, SWT.NONE);
        rootCreatedValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Spacer
        new Label(rootDetailPanel, SWT.NONE).setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));

        // Buttons
        Composite buttonRow = new Composite(rootDetailPanel, SWT.NONE);
        buttonRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 2, 1));

        editRootButton = new Button(buttonRow, SWT.PUSH);
        editRootButton.setText("Edit Root...");
        editRootButton.addListener(SWT.Selection, e -> onEditRoot());

        addDirButtonRoot = new Button(buttonRow, SWT.PUSH);
        addDirButtonRoot.setText("Add Directory...");
        addDirButtonRoot.addListener(SWT.Selection, e -> onAddDir());

        deleteRootButton = new Button(buttonRow, SWT.PUSH);
        deleteRootButton.setText("Delete Root...");
        deleteRootButton.addListener(SWT.Selection, e -> onDeleteRoot());
    }

    private void createDirDetailPanel() {
        dirDetailPanel = new Composite(detailPanel, SWT.NONE);
        dirDetailPanel.setLayout(new GridLayout(2, false));

        Label titleLabel = new Label(dirDetailPanel, SWT.NONE);
        titleLabel.setText("Directory");
        titleLabel.setFont(getApp().createFont(getDisplay(), "Segoe UI", 11, SWT.BOLD));
        titleLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 2, 1));

        new Label(dirDetailPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
                .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        new Label(dirDetailPanel, SWT.NONE).setText("Path:");
        dirPathValue = new Label(dirDetailPanel, SWT.NONE);
        dirPathValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(dirDetailPanel, SWT.NONE).setText("Created:");
        dirCreatedValue = new Label(dirDetailPanel, SWT.NONE);
        dirCreatedValue.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Spacer
        new Label(dirDetailPanel, SWT.NONE).setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));

        // Buttons
        Composite buttonRow = new Composite(dirDetailPanel, SWT.NONE);
        buttonRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 2, 1));

        addDirButton = new Button(buttonRow, SWT.PUSH);
        addDirButton.setText("Add Subdirectory...");
        addDirButton.addListener(SWT.Selection, e -> onAddDir());

        renameDirButton = new Button(buttonRow, SWT.PUSH);
        renameDirButton.setText("Rename...");
        renameDirButton.addListener(SWT.Selection, e -> onRenameDir());

        uploadFileButton = new Button(buttonRow, SWT.PUSH);
        uploadFileButton.setText("Upload File...");
        uploadFileButton.addListener(SWT.Selection, e -> onUploadFile());

        deleteDirButton = new Button(buttonRow, SWT.PUSH);
        deleteDirButton.setText("Delete...");
        deleteDirButton.addListener(SWT.Selection, e -> onDeleteDir());
    }

    private void createFileDetailPanel() {
        fileDetailPanel = new Composite(detailPanel, SWT.NONE);
        fileDetailPanel.setLayout(new GridLayout(1, false));

        fileNameLabel = new Label(fileDetailPanel, SWT.NONE);
        fileNameLabel.setFont(getApp().createFont(getDisplay(), "Segoe UI", 11, SWT.BOLD));
        fileNameLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        new Label(fileDetailPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
                .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label versionsLabel = new Label(fileDetailPanel, SWT.NONE);
        versionsLabel.setText("Version History:");

        // Versions table
        versionsTable = new DSTable<>(fileDetailPanel, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        versionsTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        versionsTable.addColumn(new DSColumn(VersionColumn.NUM, "#", DSColumnType.TEXT, 40, false, null, null));
        versionsTable.addColumn(new DSColumn(VersionColumn.MODIFIED, "Modified", DSColumnType.TEXT, 150, false, null, null));
        versionsTable.addColumn(new DSColumn(VersionColumn.SIZE, "Size", DSColumnType.TEXT, 80, false, null, null));
        versionsTable.addColumn(new DSColumn(VersionColumn.MACHINE, "Machine", DSColumnType.TEXT, 100, false, null, null));

        versionsTable.setModel(new DSTableModel<>() {
            @Override
            public List<FileVersion> getItems() {
                return versions;
            }

            @Override
            public Object getValue(FileVersion item, Enum<?> columnId) {
                int index = versions.indexOf(item);
                int versionNum = versions.size() - index;
                return switch ((VersionColumn) columnId) {
                    case NUM -> String.valueOf(versionNum);
                    case MODIFIED -> item.getServerReceivedAt() != null ? item.getServerReceivedAt() : "";
                    case SIZE -> formatSize(item.getSizeBytes());
                    case MACHINE -> item.getMachineName() != null ? item.getMachineName() : "";
                };
            }

            @Override
            public void setValue(FileVersion item, Enum<?> columnId, Object value) {
            }
        });

        versionsTable.getTable().addListener(SWT.Selection, e -> updateFileButtons());

        // Buttons
        Composite buttonRow = new Composite(fileDetailPanel, SWT.NONE);
        buttonRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));

        downloadButton = new Button(buttonRow, SWT.PUSH);
        downloadButton.setText("Download");
        downloadButton.setEnabled(false);
        downloadButton.addListener(SWT.Selection, e -> onDownloadVersion());

        deleteFileButton = new Button(buttonRow, SWT.PUSH);
        deleteFileButton.setText("Delete File...");
        deleteFileButton.addListener(SWT.Selection, e -> onDeleteFile());
    }

    private void createBottomRow() {
        Composite bottomRow = new Composite(this, SWT.NONE);
        bottomRow.setLayout(new GridLayout(2, false));
        bottomRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        addRootButton = new Button(bottomRow, SWT.PUSH);
        addRootButton.setText("Add Root...");
        addRootButton.setEnabled(false);
        addRootButton.addListener(SWT.Selection, e -> onAddRoot());

        errorLabel = new Label(bottomRow, SWT.WRAP);
        errorLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        errorLabel.setForeground(disconnectedColor);
    }

    // =========================================================================
    // Event Handlers
    // =========================================================================

    private void onConnect() {
        subapp.connectToServer();
    }

    private void onDisconnect() {
        subapp.disconnectFromServer();
        updateStatus();
        clearTree();
    }

    private void onShowDeletedChanged() {
        treeCache.clear();
        refreshTree();
    }

    private void onTreeSelection() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) {
            showEmptyPanel();
            return;
        }

        TreeItem item = selection[0];
        String type = (String) item.getData(DATA_TYPE);
        Object obj = item.getData(DATA_OBJECT);

        switch (type) {
            case TYPE_ROOT -> showRootDetail((FileRoot) obj);
            case TYPE_DIR -> showDirDetail((DirEntry) obj, item);
            case TYPE_FILE -> showFileDetail((FileInfo) obj);
            default -> showEmptyPanel();
        }
    }

    private void onTreeExpand(TreeItem item) {
        String type = (String) item.getData(DATA_TYPE);
        if (!TYPE_ROOT.equals(type)) return;

        FileRoot root = (FileRoot) item.getData(DATA_OBJECT);

        // Check if already loaded (has real children, not placeholder)
        if (item.getItemCount() == 1 && item.getItem(0).getData(DATA_TYPE) == null) {
            // Has placeholder, need to load
            loadTreeForRoot(root, item);
        }
    }

    private void onAddRoot() {
        FileRootEditDialog dlg = new FileRootEditDialog(getShell(), null);
        FileRoot result = dlg.open();

        if (result != null) {
            try {
                subapp.getClient().createRoot(result);
                refreshTree();
            } catch (IOException e) {
                showError("Failed to create root: " + e.getMessage());
                log.error("Failed to create root", e);
            }
        }
    }

    private void onEditRoot() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        FileRoot root = (FileRoot) selection[0].getData(DATA_OBJECT);
        if (root == null) return;

        FileRootEditDialog dlg = new FileRootEditDialog(getShell(), root);
        FileRoot result = dlg.open();

        if (result != null) {
            try {
                subapp.getClient().updateRoot(result);
                refreshTree();
            } catch (IOException e) {
                showError("Failed to update root: " + e.getMessage());
                log.error("Failed to update root", e);
            }
        }
    }

    private void onDeleteRoot() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        FileRoot root = (FileRoot) selection[0].getData(DATA_OBJECT);
        if (root == null) return;

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete Root");
        confirm.setMessage("Delete root '" + root.getName() + "' and all its contents?\n\nThis will soft-delete all directories and files.");
        if (confirm.open() != SWT.YES) return;

        try {
            subapp.getClient().deleteRoot(root.getId());
            treeCache.remove(root.getId());
            refreshTree();
            showEmptyPanel();
        } catch (IOException e) {
            showError("Failed to delete root: " + e.getMessage());
            log.error("Failed to delete root", e);
        }
    }

    private void onDeleteDir() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        DirEntry dir = (DirEntry) selection[0].getData(DATA_OBJECT);
        if (dir == null) return;

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete Directory");
        confirm.setMessage("Delete directory '" + dir.getName() + "' and all its contents?");
        if (confirm.open() != SWT.YES) return;

        try {
            subapp.getClient().deleteDir(dir.getDirId());
            treeCache.remove(dir.getRootId());
            refreshTree();
            showEmptyPanel();
        } catch (IOException e) {
            showError("Failed to delete directory: " + e.getMessage());
            log.error("Failed to delete directory", e);
        }
    }

    private void onAddDir() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        String type = (String) selection[0].getData(DATA_TYPE);
        int rootId;
        Integer parentId;

        if (TYPE_ROOT.equals(type)) {
            FileRoot root = (FileRoot) selection[0].getData(DATA_OBJECT);
            rootId = root.getId();
            parentId = null;
        } else if (TYPE_DIR.equals(type)) {
            DirEntry dir = (DirEntry) selection[0].getData(DATA_OBJECT);
            rootId = dir.getRootId();
            parentId = dir.getDirId();
        } else {
            return;
        }

        InputDialog dlg = new InputDialog(getShell(), "Add Directory", "Directory name:", "");
        String name = dlg.open();
        if (name == null || name.isBlank()) return;

        try {
            subapp.getClient().createDir(rootId, parentId, name);
            treeCache.remove(rootId);
            refreshTree();
        } catch (IOException e) {
            showError("Failed to create directory: " + e.getMessage());
            log.error("Failed to create directory", e);
        }
    }

    private void onRenameDir() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        DirEntry dir = (DirEntry) selection[0].getData(DATA_OBJECT);
        if (dir == null) return;

        InputDialog dlg = new InputDialog(getShell(), "Rename Directory", "New name:", dir.getName());
        String newName = dlg.open();
        if (newName == null || newName.isBlank() || newName.equals(dir.getName())) return;

        try {
            subapp.getClient().renameDir(dir.getDirId(), newName);
            treeCache.remove(dir.getRootId());
            refreshTree();
        } catch (IOException e) {
            showError("Failed to rename directory: " + e.getMessage());
            log.error("Failed to rename directory", e);
        }
    }

    private void onUploadFile() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        DirEntry dir = (DirEntry) selection[0].getData(DATA_OBJECT);
        if (dir == null) return;

        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setText("Select File to Upload");
        String filePath = dialog.open();
        if (filePath == null) return;

        try {
            Path path = Path.of(filePath);
            byte[] content = Files.readAllBytes(path);
            String fileName = path.getFileName().toString();
            String machineName = System.getenv("COMPUTERNAME");

            subapp.getClient().uploadFile(dir.getDirId(), fileName, content, machineName);
            treeCache.remove(dir.getRootId());
            refreshTree();

            MessageBox msg = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
            msg.setText("Upload Complete");
            msg.setMessage("Uploaded: " + fileName);
            msg.open();
        } catch (IOException e) {
            showError("Upload failed: " + e.getMessage());
            log.error("Upload failed", e);
        }
    }

    private void onDeleteFile() {
        TreeItem[] selection = tree.getSelection();
        if (selection.length == 0) return;

        FileInfo file = (FileInfo) selection[0].getData(DATA_OBJECT);
        if (file == null) return;

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete File");
        confirm.setMessage("Delete file '" + file.getName() + "'?");
        if (confirm.open() != SWT.YES) return;

        try {
            subapp.getClient().deleteFile(file.getFileId());
            // Find root ID from parent directory
            TreeItem fileItem = selection[0];
            TreeItem dirItem = fileItem.getParentItem();
            if (dirItem != null) {
                DirEntry parentDir = (DirEntry) dirItem.getData(DATA_OBJECT);
                if (parentDir != null) {
                    treeCache.remove(parentDir.getRootId());
                }
            }
            refreshTree();
            showEmptyPanel();
        } catch (IOException e) {
            showError("Failed to delete file: " + e.getMessage());
            log.error("Failed to delete file", e);
        }
    }

    private void onDownloadVersion() {
        FileVersion version = versionsTable.getSelection();
        if (version == null) return;

        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save Version");

        TreeItem[] selection = tree.getSelection();
        if (selection.length > 0) {
            FileInfo file = (FileInfo) selection[0].getData(DATA_OBJECT);
            if (file != null) {
                dialog.setFileName(file.getName());
            }
        }

        String path = dialog.open();
        if (path == null) return;

        try {
            byte[] content = subapp.getClient().downloadVersion(version.getVersionId());
            Files.write(Path.of(path), content);

            MessageBox msg = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
            msg.setText("Download Complete");
            msg.setMessage("File saved to:\n" + path);
            msg.open();
        } catch (IOException e) {
            showError("Download failed: " + e.getMessage());
            log.error("Download failed", e);
        }
    }

    private void updateFileButtons() {
        downloadButton.setEnabled(versionsTable.getSelection() != null);
    }

    // =========================================================================
    // Detail Panel Display
    // =========================================================================

    private void showEmptyPanel() {
        detailStackLayout.topControl = emptyPanel;
        detailPanel.layout();
    }

    private void showRootDetail(FileRoot root) {
        rootNameValue.setText(root.getName() != null ? root.getName() : "");
        rootDescValue.setText(root.getDescription() != null ? root.getDescription() : "");
        rootIgnoreValue.setText(root.getIgnore() != null ? root.getIgnore() : "");
        rootCreatedValue.setText(root.getCreatedAt() != null ? root.getCreatedAt() : "");

        detailStackLayout.topControl = rootDetailPanel;
        detailPanel.layout();
    }

    private void showDirDetail(DirEntry dir, TreeItem item) {
        // Build path by traversing parents
        StringBuilder path = new StringBuilder();
        TreeItem current = item;
        while (current != null && TYPE_DIR.equals(current.getData(DATA_TYPE))) {
            if (path.length() > 0) path.insert(0, "/");
            path.insert(0, ((DirEntry) current.getData(DATA_OBJECT)).getName());
            current = current.getParentItem();
        }
        dirPathValue.setText("/" + path);
        dirCreatedValue.setText(dir.getCreatedAt() != null ? dir.getCreatedAt() : "");

        detailStackLayout.topControl = dirDetailPanel;
        detailPanel.layout();
    }

    private void showFileDetail(FileInfo file) {
        fileNameLabel.setText(file.getName() + " (" + (file.isDeleted() ? "deleted" : "active") + ")");

        // Load versions
        versions.clear();
        try {
            versions = subapp.getClient().getVersions(file.getFileId());
        } catch (IOException e) {
            log.error("Failed to load versions", e);
        }
        versionsTable.refresh();
        downloadButton.setEnabled(false);

        detailStackLayout.topControl = fileDetailPanel;
        detailPanel.layout();
    }

    // =========================================================================
    // Tree Management
    // =========================================================================

    private void clearTree() {
        tree.removeAll();
        roots.clear();
        treeCache.clear();
        showEmptyPanel();
    }

    private void refreshTree() {
        if (!subapp.isConnected()) {
            clearTree();
            return;
        }

        try {
            roots = subapp.getClient().getRoots();
        } catch (IOException e) {
            showError("Failed to load roots: " + e.getMessage());
            log.error("Failed to load roots", e);
            return;
        }

        tree.removeAll();

        for (FileRoot root : roots) {
            TreeItem rootItem = new TreeItem(tree, SWT.NONE);
            rootItem.setText(root.getName());
            rootItem.setData(DATA_TYPE, TYPE_ROOT);
            rootItem.setData(DATA_OBJECT, root);

            // Add placeholder for expand indicator
            new TreeItem(rootItem, SWT.NONE);
        }

        clearError();
    }

    private void loadTreeForRoot(FileRoot root, TreeItem rootItem) {
        boolean includeDeleted = showDeletedCheckbox.getSelection();

        TreeResponse treeData;
        try {
            treeData = subapp.getClient().getTree(root.getId(), includeDeleted);
            treeCache.put(root.getId(), treeData);
        } catch (IOException e) {
            showError("Failed to load tree: " + e.getMessage());
            log.error("Failed to load tree for root {}", root.getId(), e);
            return;
        }

        // Clear placeholder
        rootItem.removeAll();

        // Build directory tree
        Map<Integer, TreeItem> dirItems = new HashMap<>();

        // First pass: create items for root-level directories (parentId == null)
        for (DirEntry dir : treeData.getDirs()) {
            if (dir.getParentId() == null) {
                TreeItem dirItem = new TreeItem(rootItem, SWT.NONE);
                setupDirItem(dirItem, dir);
                dirItems.put(dir.getDirId(), dirItem);
            }
        }

        // Second pass: create items for subdirectories
        boolean changed = true;
        while (changed) {
            changed = false;
            for (DirEntry dir : treeData.getDirs()) {
                if (dir.getParentId() != null && !dirItems.containsKey(dir.getDirId())) {
                    TreeItem parentItem = dirItems.get(dir.getParentId());
                    if (parentItem != null) {
                        TreeItem dirItem = new TreeItem(parentItem, SWT.NONE);
                        setupDirItem(dirItem, dir);
                        dirItems.put(dir.getDirId(), dirItem);
                        changed = true;
                    }
                }
            }
        }

        // Add files to their directories
        for (FileInfo file : treeData.getFiles()) {
            TreeItem parentItem = dirItems.get(file.getDirId());
            if (parentItem != null) {
                TreeItem fileItem = new TreeItem(parentItem, SWT.NONE);
                setupFileItem(fileItem, file);
            }
        }
    }

    private void setupDirItem(TreeItem item, DirEntry dir) {
        item.setText(dir.getName());
        item.setData(DATA_TYPE, TYPE_DIR);
        item.setData(DATA_OBJECT, dir);
        if (dir.isDeleted()) {
            item.setForeground(deletedColor);
        }
    }

    private void setupFileItem(TreeItem item, FileInfo file) {
        item.setText(file.getName());
        item.setData(DATA_TYPE, TYPE_FILE);
        item.setData(DATA_OBJECT, file);
        if (file.isDeleted()) {
            item.setForeground(deletedColor);
        }
    }

    // =========================================================================
    // Connection Callbacks
    // =========================================================================

    public void onConnecting(int attempt, int maxAttempts) {
        if (isDisposed()) return;

        String maxStr = maxAttempts == -1 ? "∞" : String.valueOf(maxAttempts);
        statusLabel.setText("Connecting... (" + attempt + "/" + maxStr + ")");
        statusLabel.setForeground(connectingColor);

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        addRootButton.setEnabled(false);

        clearError();
        statusLabel.getParent().layout(true);
    }

    public void onConnected() {
        if (isDisposed()) return;

        statusLabel.setText("Connected to " + subapp.getServerUrl());
        statusLabel.setForeground(connectedColor);

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        addRootButton.setEnabled(true);

        clearError();
        statusLabel.getParent().layout(true);

        refreshTree();
    }

    public void onDisconnected(String reason) {
        if (isDisposed()) return;

        statusLabel.setText("Disconnected");
        statusLabel.setForeground(disconnectedColor);

        connectButton.setEnabled(true);
        disconnectButton.setEnabled(false);
        addRootButton.setEnabled(false);

        if (reason != null) {
            showError(reason);
        }

        clearTree();
        statusLabel.getParent().layout(true);
    }

    public void onRetryScheduled(long delayMs) {
        if (isDisposed()) return;

        long delaySec = delayMs / 1000;
        statusLabel.setText("Retry in " + delaySec + "s...");
        statusLabel.setForeground(connectingColor);
        statusLabel.getParent().layout(true);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void updateStatus() {
        if (statusLabel == null || statusLabel.isDisposed()) return;

        boolean connected = subapp.isConnected();
        boolean connecting = subapp.isConnecting();

        if (connected) {
            statusLabel.setText("Connected to " + subapp.getServerUrl());
            statusLabel.setForeground(connectedColor);
        } else if (connecting) {
            statusLabel.setText("Connecting...");
            statusLabel.setForeground(connectingColor);
        } else {
            statusLabel.setText("Disconnected");
            statusLabel.setForeground(disconnectedColor);
        }

        connectButton.setEnabled(!connected && !connecting);
        disconnectButton.setEnabled(connected || connecting);
        addRootButton.setEnabled(connected);

        statusLabel.getParent().layout(true);
    }

    private void showError(String message) {
        if (errorLabel != null && !errorLabel.isDisposed()) {
            errorLabel.setText(message);
        }
    }

    private void clearError() {
        if (errorLabel != null && !errorLabel.isDisposed()) {
            errorLabel.setText("");
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    private void disposeColors() {
        if (connectedColor != null && !connectedColor.isDisposed()) connectedColor.dispose();
        if (connectingColor != null && !connectingColor.isDisposed()) connectingColor.dispose();
        if (disconnectedColor != null && !disconnectedColor.isDisposed()) disconnectedColor.dispose();
        if (deletedColor != null && !deletedColor.isDisposed()) deletedColor.dispose();
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        if (becameVisible) {
            updateStatus();
            if (subapp.isConnected()) {
                refreshTree();
            }
        }
    }
}
