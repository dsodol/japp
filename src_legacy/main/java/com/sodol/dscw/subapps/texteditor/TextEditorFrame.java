package com.sodol.dscw.subapps.texteditor;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Text editor frame - demonstrates stateful frame with dirty tracking.
 */
public class TextEditorFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static int untitledCounter = 0;

    private TextEditorFrameSettings settings;
    private final TextEditorSubapp subapp;
    private Path filePath;
    private int untitledNumber;
    private Text textWidget;
    private String savedContent = "";
    private boolean dirty = false;

    public TextEditorFrame(TextEditorSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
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
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new TextEditorFrameSettings();
        settings.setInstanceId(getId().getSuffix());
        AppSettings2.load(settings);

        setLayout(new FillLayout());

        textWidget = new Text(this, SWT.MULTI | SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
        textWidget.setFont(this.getApp().getAppFont());

        // Load file content if path exists
        if (filePath != null && Files.exists(filePath)) {
            try {
                String content = Files.readString(filePath);
                textWidget.setText(content);
                savedContent = content;
            } catch (IOException e) {
                log.error("Failed to load file: {}", filePath, e);
                textWidget.setText("Error loading file: " + e.getMessage());
            }
        } else if (filePath == null) {
            untitledNumber = ++untitledCounter;
        }

        // Track modifications
        textWidget.addModifyListener(e -> {
            boolean wasDirty = dirty;
            dirty = !textWidget.getText().equals(savedContent);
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
        if (subapp != null) {
            subapp.onFrameClosed(this);
        }
        this.getApp().getFrameManager().removeFrame(this);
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
            // Gaining focus — take control of Save menu
            getApp().getMenu().setSaveHandler(this::save);
            getApp().getMenu().setSaveAsHandler(this::saveAs);
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            // Losing focus — release control
            getApp().getMenu().setSaveHandler(null);
            getApp().getMenu().setSaveAsHandler(null);
        }
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    public void setFilePath(Path path) {
        Path oldPath = this.filePath;
        this.filePath = path;
        if (subapp != null && (oldPath != null || path != null)) {
            subapp.onPathChanged(this, oldPath, path);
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

    public String getContent() {
        return textWidget != null ? textWidget.getText() : "";
    }

    public void setContent(String content) {
        if (textWidget != null) {
            textWidget.setText(content);
        }
    }
}
