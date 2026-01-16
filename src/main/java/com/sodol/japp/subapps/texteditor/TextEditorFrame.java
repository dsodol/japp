package com.sodol.japp.subapps.texteditor;
import com.sodol.japp.core.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Text editor frame - demonstrates stateful frame with dirty tracking.
 */
public class TextEditorFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static int untitledCounter = 0;

    //private final TextEditorSubapp subapp;
    private Path filePath;
    private int untitledNumber;
    private StyledText textWidget;
    private String savedContent = "";
    private boolean dirty = false;

    // Undo/redo support
    private static final int MAX_UNDO_STACK_SIZE = 100;
    private final Deque<String> undoStack = new ArrayDeque<>();
    private final Deque<String> redoStack = new ArrayDeque<>();
    private String lastSnapshot = "";
    private boolean undoInProgress = false;  // Prevents recursive snapshots during undo/redo

    public TextEditorFrame(TextEditorSubapp subapp, Path path) {
        super(subapp);
        this.filePath = path;
        if (path == null) {
            this.untitledNumber = ++untitledCounter;
        }
    }

    // =========================================================================
    // ContentFrame Implementation
    // =========================================================================

    @Override
    public FrameId getId() {
        if (filePath != null) {
            return FrameId.of(TextEditorSubapp.class, TextEditorFrame.class, filePath.toString());
        } else {
            return FrameId.of(TextEditorSubapp.class, TextEditorFrame.class, "new:" + untitledNumber);
        }
    }

    @Override
    public String getTitle() {
        String name;
        if (filePath != null) {
            name = filePath.getFileName().toString();
        } else {
            name = "Untitled-" + untitledNumber;
        }
        return dirty ? "*" + name : name;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void saveInnerUISettings() {
    }

    @Override
    public void createContent() {
/*
        settings = new TextEditorFrameSettings();
        settings.setInstanceId(getId().getSuffix());
        AppSettings2.load(settings);
*/

        setLayout(new FillLayout());

        textWidget = new StyledText(this, SWT.MULTI | SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
        //textWidget.setFont(this.getApp().getAppFont());

        // Load file content if path exists
        if (filePath != null && Files.exists(filePath)) {
            try {
                String content = Files.readString(filePath);
                textWidget.setText(content);
                savedContent = content;
                lastSnapshot = content;
            } catch (IOException e) {
                log.error("Failed to load file: {}", filePath, e);
                textWidget.setText("Error loading file: " + e.getMessage());
            }
        } else {
            lastSnapshot = "";
        }

        // Track modifications and capture undo snapshots
        textWidget.addModifyListener(e -> {
            if (undoInProgress) return;  // Skip during undo/redo operations

            String currentText = textWidget.getText();

            // Capture snapshot for undo (only if text actually changed)
            if (!currentText.equals(lastSnapshot)) {
                // Push previous state to undo stack
                if (undoStack.size() >= MAX_UNDO_STACK_SIZE) {
                    undoStack.removeLast();
                }
                undoStack.push(lastSnapshot);
                lastSnapshot = currentText;
                redoStack.clear();  // New edit clears redo history
            }

            // Update dirty state
            boolean wasDirty = dirty;
            dirty = !currentText.equals(savedContent);
            if (dirty != wasDirty) {
                updateTabText();
            }
        });

        log.debug("Created TextEditorFrame content: {}", getId());
    }

    @Override
    public boolean canClose() {
        if (!dirty) {
            return true;
        }

        MessageBox mb = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO | SWT.CANCEL);
        mb.setText("Save Changes?");
        mb.setMessage("Do you want to save changes to " + getTitle().replace("*", "") + "?");

        int result = mb.open();
        switch (result) {
            case SWT.YES:
                return save();
            case SWT.NO:
                return true;
            case SWT.CANCEL:
            default:
                return false;
        }
    }

    @Override
    public void handleCloseRequest() {
        getOwnerSubapp().onFrameClosed(this);
        this.getApp().removeFrame(this);
    }

    @Override
    public void onGlobalFontChanged(Font font) {
        if (textWidget != null && !textWidget.isDisposed()) {
            textWidget.setFont(font);
        }
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        super.onFrameStateChanged(oldState, newState);

        if (newState == FrameState.ROUTED_VISIBLE) {
            // Gaining focus — take control of menus
            BaseAppMenu menu = getApp().getMenu();
            menu.setSaveHandler(this::save);
            menu.setSaveAsHandler(this::saveAs);
            menu.setUndoHandler(this::undo);
            menu.setRedoHandler(this::redo);
            menu.setCutHandler(textWidget::cut);
            menu.setCopyHandler(textWidget::copy);
            menu.setPasteHandler(textWidget::paste);
            menu.setSelectAllHandler(textWidget::selectAll);
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            // Losing focus — release control
            BaseAppMenu menu = getApp().getMenu();
            menu.setSaveHandler(null);
            menu.setSaveAsHandler(null);
            menu.setUndoHandler(null);
            menu.setRedoHandler(null);
            menu.setCutHandler(null);
            menu.setCopyHandler(null);
            menu.setPasteHandler(null);
            menu.setSelectAllHandler(null);
        }
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    public void setFilePath(Path path) {
        Path oldPath = this.filePath;
        this.filePath = path;
        if (oldPath != null || path != null) {
            getOwnerSubapp().onPathChanged(this, oldPath, path);
        }
    }

    public Path getFilePath() {
        return filePath;
    }

    public boolean save() {
        if (filePath == null) {
            return saveAs();
        }

        try {
            Files.writeString(filePath, textWidget.getText());
            savedContent = textWidget.getText();
            dirty = false;
            updateTabText();
            log.info("Saved file: {}", filePath);
            return true;
        } catch (IOException e) {
            log.error("Failed to save file: {}", filePath, e);
            MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            mb.setText("Save Error");
            mb.setMessage("Failed to save file: " + e.getMessage());
            mb.open();
            return false;
        }
    }

    public boolean saveAs() {
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save As");
        dialog.setFilterExtensions(new String[]{"*.txt", "*.*"});
        dialog.setFilterNames(new String[]{"Text Files (*.txt)", "All Files (*.*)"});

        if (filePath != null) {
            dialog.setFileName(filePath.getFileName().toString());
            dialog.setFilterPath(filePath.getParent().toString());
        }

        String result = dialog.open();
        if (result == null) {
            return false;
        }

        setFilePath(Path.of(result));
        return save();
    }

    public boolean isDirty() {
        return dirty;
    }

    // =========================================================================
    // Undo/Redo
    // =========================================================================

    public void undo() {
        if (undoStack.isEmpty()) return;

        undoInProgress = true;
        try {
            String currentText = textWidget.getText();
            redoStack.push(currentText);
            String previousText = undoStack.pop();
            textWidget.setText(previousText);
            lastSnapshot = previousText;

            // Update dirty state
            boolean wasDirty = dirty;
            dirty = !previousText.equals(savedContent);
            if (dirty != wasDirty) {
                updateTabText();
            }
        } finally {
            undoInProgress = false;
        }
    }

    public void redo() {
        if (redoStack.isEmpty()) return;

        undoInProgress = true;
        try {
            String currentText = textWidget.getText();
            undoStack.push(currentText);
            String nextText = redoStack.pop();
            textWidget.setText(nextText);
            lastSnapshot = nextText;

            // Update dirty state
            boolean wasDirty = dirty;
            dirty = !nextText.equals(savedContent);
            if (dirty != wasDirty) {
                updateTabText();
            }
        } finally {
            undoInProgress = false;
        }
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public String getContent() {
        return textWidget != null ? textWidget.getText() : "";
    }

    public void setContent(String content) {
        if (textWidget != null) {
            textWidget.setText(content);
        }
    }

    @Override
    public TextEditorSubapp getOwnerSubapp() {
        return (TextEditorSubapp) super.getOwnerSubapp();
    }
}
