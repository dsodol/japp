package com.sodol.japp.subapps.claude;

import com.sodol.japp.core.App;
import com.sodol.japp.shared.ChatInputArea;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Claude-specific chat input area with an additional toggle button
 * for showing/hiding the original Claude.ai web input area.
 */
public class ClaudeChatInputArea extends ChatInputArea {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Button toggleWebInputButton;
    private Image visibilityOnIcon;
    private Image visibilityOffIcon;
    private Image stopIcon;
    private Runnable toggleListener;
    private Runnable stopListener;
    private boolean processing = false;

    public ClaudeChatInputArea(Composite parent, int style, App app) {
        super(parent, style, app);
    }

    @Override
    protected void createContent() {
        super.createContent();
        createToggleButton();

        // Override send button behavior to support stop during processing
        // Remove existing listeners and add our own
        for (var listener : sendButton.getListeners(SWT.Selection)) {
            sendButton.removeListener(SWT.Selection, listener);
        }
        sendButton.addListener(SWT.Selection, e -> {
            if (processing) {
                if (stopListener != null) stopListener.run();
            } else {
                if (sendListener != null) sendListener.run();
            }
        });
    }

    @Override
    protected void loadIcons() {
        super.loadIcons();
        Path wd = getApp().getWorkingDirectory();
        visibilityOnIcon = loadIcon(wd.resolve("data/google_icons/06_security/visibility.png"), false);
        visibilityOffIcon = loadIcon(wd.resolve("data/google_icons/06_security/visibility_off.png"), false);
        stopIcon = loadIcon(wd.resolve("data/google_icons/08_media_controls/stop.png"), false);
    }

    private void createToggleButton() {
        toggleWebInputButton = new Button(buttonCol, SWT.PUSH | SWT.FLAT);
        toggleWebInputButton.setImage(visibilityOnIcon);
        toggleWebInputButton.setToolTipText("Hide Claude.ai input area");
        toggleWebInputButton.addListener(SWT.Selection, e -> {
            if (toggleListener != null) {
                toggleListener.run();
            }
        });
    }

    /**
     * Set the listener to be called when the toggle button is clicked.
     */
    public void setToggleListener(Runnable listener) {
        this.toggleListener = listener;
    }

    /**
     * Update the button icon and tooltip based on the hidden state.
     * Called by ClaudeFrame after toggling the web input area.
     */
    public void setWebInputHidden(boolean hidden) {
        if (toggleWebInputButton == null || toggleWebInputButton.isDisposed()) {
            return;
        }
        toggleWebInputButton.setImage(hidden ? visibilityOffIcon : visibilityOnIcon);
        toggleWebInputButton.setToolTipText(hidden
            ? "Show Claude.ai input area"
            : "Hide Claude.ai input area");
    }

    /**
     * Set the listener to be called when stop is clicked during processing.
     */
    public void setStopListener(Runnable listener) {
        this.stopListener = listener;
    }

    /**
     * Set the processing state. When processing:
     * - Send button changes to stop icon
     * - Clicking it triggers stopListener instead of sendListener
     */
    public void setProcessingState(boolean isProcessing) {
        if (sendButton == null || sendButton.isDisposed()) {
            return;
        }
        this.processing = isProcessing;
        if (isProcessing) {
            sendButton.setImage(stopIcon);
            sendButton.setToolTipText("Stop response");
        } else {
            sendButton.setImage(sendIcon);
            sendButton.setToolTipText("Send message");
        }
    }

    /**
     * Check if currently in processing state.
     */
    public boolean isProcessing() {
        return processing;
    }

    @Override
    protected void disposeIcons() {
        super.disposeIcons();
        if (visibilityOnIcon != null && !visibilityOnIcon.isDisposed()) {
            visibilityOnIcon.dispose();
        }
        if (visibilityOffIcon != null && !visibilityOffIcon.isDisposed()) {
            visibilityOffIcon.dispose();
        }
        if (stopIcon != null && !stopIcon.isDisposed()) {
            stopIcon.dispose();
        }
    }
}
