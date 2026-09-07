package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.Global_UI_Utils;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Reusable chat input area component.
 * Contains a multi-line text input and a button panel (send, history, blurb, excavate).
 * Button layout is dynamic: single column when tall enough, 2x2 grid when cramped.
 */
public class ChatInputArea extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // UI components
    protected Text inputText;
    protected Button sendButton;
    protected Button historyButton;
    protected Button blurbButton;
    protected Button excavateButton;
    protected Composite buttonCol;
    protected GridLayout buttonLayout;

    // Icons
    protected Image sendIcon;
    protected Image historyIcon;
    protected Image blurbIcon;
    protected Image excavateIcon;

    // Configuration
    protected String sendKeyMode = "ctrl_enter";

    // Listener for send action
    protected Runnable sendListener;

    protected final App app;

    public App getApp() {
        return app;
    }

    public ChatInputArea(Composite parent, int style, App app) {
        super(parent, style);
        this.app = app;
        createContent();
    }

    protected void createContent() {
        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 5;
        layout.marginHeight = 5;
        setLayout(layout);

        // Text input with word wrap and vertical scrollbar
        inputText = new Text(this, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        inputText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Apply editor font from app settings
        FontDataCfg editorFontCfg = app.getDefaultEditorFontDataCfg();
        if (editorFontCfg != null) {
            Font chatFont = Global_UI_Utils.createFont(editorFontCfg.toFontData());
            inputText.setFont(chatFont);
        }

        // Load icons
        loadIcons();

        // Button grid (dynamic: 1 column when tall, 2 columns when cramped)
        buttonCol = new Composite(this, SWT.NONE);
        buttonCol.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, false, false));
        buttonLayout = new GridLayout(2, true);
        buttonLayout.marginWidth = 0;
        buttonLayout.marginHeight = 0;
        buttonLayout.horizontalSpacing = 2;
        buttonLayout.verticalSpacing = 2;
        buttonCol.setLayout(buttonLayout);

        // Send button
        sendButton = new Button(buttonCol, SWT.PUSH | SWT.FLAT);
        sendButton.setImage(sendIcon);
        sendButton.setToolTipText("Send message");
        sendButton.addListener(SWT.Selection, e -> {
            if (sendListener != null) sendListener.run();
        });

        // History button
        historyButton = new Button(buttonCol, SWT.PUSH | SWT.FLAT);
        historyButton.setImage(historyIcon);
        historyButton.setToolTipText("Message history");

        // Blurb button
        blurbButton = new Button(buttonCol, SWT.PUSH | SWT.FLAT);
        blurbButton.setImage(blurbIcon);
        blurbButton.setToolTipText("Insert blurb");

        // Excavate button
        excavateButton = new Button(buttonCol, SWT.PUSH | SWT.FLAT);
        excavateButton.setImage(excavateIcon);
        excavateButton.setToolTipText("View all messages");

        // Key listener for send shortcuts
        inputText.addListener(SWT.KeyDown, e -> {
            if (shouldSend(e)) {
                e.doit = false;
                if (sendListener != null) sendListener.run();
            }
        });

        // Context menu for input text
        createInputContextMenu();

        // Dispose icons when widget is disposed
        addListener(SWT.Dispose, e -> disposeIcons());

        // Dynamic button layout based on available height
        addListener(SWT.Resize, e -> updateButtonLayout());
        // Initial layout calculation (deferred to after layout is complete)
        getDisplay().asyncExec(this::updateButtonLayout);
    }

    /**
     * Switch button layout between 1 column (when tall) and 2 columns (when cramped).
     */
    protected void updateButtonLayout() {
        if (isDisposed() || buttonCol == null || buttonCol.isDisposed()) return;
        if (sendButton == null || sendButton.isDisposed()) return;

        int availableHeight = getClientArea().height;

        // Calculate threshold dynamically from actual button size and the actual button count.
        // Subclasses add buttons to buttonCol (e.g. an attach button), so the count must be
        // read from the widget tree: a hard-coded 4 chose one column for a taller column, and
        // GridLayout then forced the whole row (input text included) past the visible bottom.
        int buttonCount = buttonCol.getChildren().length;
        int buttonHeight = sendButton.computeSize(SWT.DEFAULT, SWT.DEFAULT).y;
        int singleColumnMinHeight = (buttonCount * buttonHeight)
                + (Math.max(0, buttonCount - 1) * buttonLayout.verticalSpacing);

        int desiredColumns = (availableHeight >= singleColumnMinHeight) ? 1 : 2;

        log.trace("updateButtonLayout: height={}, buttons={}, buttonHeight={}, threshold={}, desiredColumns={}, currentColumns={}",
                availableHeight, buttonCount, buttonHeight, singleColumnMinHeight, desiredColumns, buttonLayout.numColumns);

        if (buttonLayout.numColumns != desiredColumns) {
            buttonLayout.numColumns = desiredColumns;
            buttonCol.layout(true);
            layout(true);  // Parent must relayout to accommodate buttonCol's new size
            log.debug("Layout changed to {} columns", desiredColumns);
        }
    }

    protected void createInputContextMenu() {
        Menu menu = new Menu(inputText);
        inputText.setMenu(menu);

        MenuItem copyItem = new MenuItem(menu, SWT.PUSH);
        copyItem.setText("&Copy\tCtrl+C");
        copyItem.addListener(SWT.Selection, e -> inputText.copy());

        MenuItem pasteItem = new MenuItem(menu, SWT.PUSH);
        pasteItem.setText("&Paste\tCtrl+V");
        pasteItem.addListener(SWT.Selection, e -> inputText.paste());

        new MenuItem(menu, SWT.SEPARATOR);

        MenuItem selectAllItem = new MenuItem(menu, SWT.PUSH);
        selectAllItem.setText("Select &All\tCtrl+A");
        selectAllItem.addListener(SWT.Selection, e -> inputText.selectAll());

        // Enable/disable items based on selection and clipboard
        menu.addListener(SWT.Show, e -> {
            copyItem.setEnabled(inputText.getSelectionCount() > 0);
        });
    }

    protected void loadIcons() {
        Path wd = app.getWorkingDirectory();
        Path sendIconPath = wd.resolve("data/google_icons/04_navigation/up.png");
        Path historyIconPath = wd.resolve("data/google_icons/18_miscellaneous/timeline.png");
        Path blurbIconPath = wd.resolve("data/google_icons/10_communication/comment.png");
        Path excavateIconPath = wd.resolve("data/google_icons/05_common_actions/download.png");

        sendIcon = loadIcon(sendIconPath, false);
        historyIcon = loadIcon(historyIconPath, false);
        blurbIcon = loadIcon(blurbIconPath, false);
        excavateIcon = loadIcon(excavateIconPath, false);
    }

    protected Image loadIcon(Path path, boolean cropTransparent) {
        try {
            ImageData data = new ImageData(path.toString());
            if (cropTransparent) {
                data = cropTransparentBorders(data);
            }
            return new Image(getDisplay(), data.scaledTo(24, 24));
        } catch (Exception e) {
            log.warn("Failed to load icon: {}", path, e);
            return null;
        }
    }

    protected ImageData cropTransparentBorders(ImageData data) {
        if (data.alphaData == null) return data;

        int left = data.width, right = 0, top = data.height, bottom = 0;

        for (int y = 0; y < data.height; y++) {
            for (int x = 0; x < data.width; x++) {
                int alpha = data.alphaData[y * data.width + x] & 0xFF;
                if (alpha > 0) {
                    left = Math.min(left, x);
                    right = Math.max(right, x);
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                }
            }
        }

        if (left > right || top > bottom) return data;

        int newWidth = right - left + 1;
        int newHeight = bottom - top + 1;

        ImageData cropped = new ImageData(newWidth, newHeight, data.depth, data.palette);
        cropped.alphaData = new byte[newWidth * newHeight];

        for (int y = 0; y < newHeight; y++) {
            for (int x = 0; x < newWidth; x++) {
                cropped.setPixel(x, y, data.getPixel(x + left, y + top));
                cropped.alphaData[y * newWidth + x] = data.alphaData[(y + top) * data.width + (x + left)];
            }
        }

        return cropped;
    }

    protected void disposeIcons() {
        if (sendIcon != null && !sendIcon.isDisposed()) sendIcon.dispose();
        if (historyIcon != null && !historyIcon.isDisposed()) historyIcon.dispose();
        if (blurbIcon != null && !blurbIcon.isDisposed()) blurbIcon.dispose();
        if (excavateIcon != null && !excavateIcon.isDisposed()) excavateIcon.dispose();
    }

    protected boolean shouldSend(Event e) {
        return switch (sendKeyMode) {
            case "ctrl_enter", "Ctrl+Enter" -> e.keyCode == SWT.CR && (e.stateMask & SWT.CTRL) != 0;
            case "shift_enter", "Shift+Enter" -> e.keyCode == SWT.CR && (e.stateMask & SWT.SHIFT) != 0;
            case "enter", "Enter" -> e.keyCode == SWT.CR && e.stateMask == 0;
            default -> e.keyCode == SWT.CR && (e.stateMask & SWT.CTRL) != 0;
        };
    }

    // =========================================================================
    // Public API
    // =========================================================================

    public void setSendListener(Runnable listener) {
        this.sendListener = listener;
    }

    /**
     * Set the send key mode.
     * @param mode "Ctrl+Enter", "Shift+Enter", or "Enter"
     */
    public void setSendKeyMode(String mode) {
        if (mode != null) {
            this.sendKeyMode = mode;
        }
    }

    public void setHistoryButtonListener(Listener listener) {
        historyButton.addListener(SWT.Selection, listener);
    }

    public void setBlurbButtonListener(Listener listener) {
        blurbButton.addListener(SWT.Selection, listener);
    }

    public void setExcavateButtonListener(Listener listener) {
        excavateButton.addListener(SWT.Selection, listener);
    }

    public String getText() {
        return inputText.getText();
    }

    public void setText(String text) {
        inputText.setText(text);
    }

    public void clearAndFocus() {
        inputText.setText("");
        inputText.setFocus();
    }

    public void insertAtCaret(String text) {
        int caretPos = inputText.getCaretPosition();
        String current = inputText.getText();
        String newText = current.substring(0, caretPos) + text + current.substring(caretPos);
        inputText.setText(newText);
        inputText.setSelection(caretPos + text.length());
        inputText.setFocus();
    }

    public Text getInputText() {
        return inputText;
    }

    public Button getBlurbButton() {
        return blurbButton;
    }

    public Button getSendButton() {
        return sendButton;
    }

    /**
     * Apply font from app settings.
     * Called by frame's font change handler.
     */
    public void applyFont(Font font) {
        if (inputText != null && !inputText.isDisposed() && font != null && !font.isDisposed()) {
            inputText.setRedraw(false);
            inputText.setFont(font);
            inputText.setRedraw(true);
        }
    }
}
