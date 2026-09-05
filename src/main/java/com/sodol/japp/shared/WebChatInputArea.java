package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Chat input area for frames that drive a web chat in an embedded browser.
 *
 * <p>Adds two things to {@link ChatInputArea}: a toggle button that shows/hides the site's own
 * composer inside the page, and a send button that doubles as a stop button while the site is
 * generating a response.
 *
 * <p>{@code siteName} only appears in tooltips ("Hide Claude.ai input area").
 */
public class WebChatInputArea extends ChatInputArea {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Button toggleWebInputButton;
    private Image visibilityOnIcon;
    private Image visibilityOffIcon;
    private Image stopIcon;
    private Runnable toggleListener;
    private Runnable stopListener;
    private boolean processing = false;

    /**
     * The site label used in tooltips. Assigned before {@code super()} finishes constructing the
     * widgets is impossible, so tooltips are (re)applied by {@link #setSiteName} right after
     * construction rather than read during {@link #createContent()}.
     */
    private String siteName = "the site";

    public WebChatInputArea(Composite parent, int style, App app) {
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
        toggleWebInputButton.setToolTipText("Hide " + siteName + " input area");
        toggleWebInputButton.addListener(SWT.Selection, e -> {
            if (toggleListener != null) {
                toggleListener.run();
            }
        });
    }

    /**
     * Name the site for tooltip purposes. Call right after construction; the frame knows its site,
     * this widget does not.
     */
    public void setSiteName(String siteName) {
        this.siteName = siteName;
        setWebInputHidden(false);
    }

    /**
     * Set the listener to be called when the toggle button is clicked.
     */
    public void setToggleListener(Runnable listener) {
        this.toggleListener = listener;
    }

    /**
     * Update the button icon and tooltip based on the hidden state.
     * Called by the frame after toggling the web input area.
     */
    public void setWebInputHidden(boolean hidden) {
        if (toggleWebInputButton == null || toggleWebInputButton.isDisposed()) {
            return;
        }
        toggleWebInputButton.setImage(hidden ? visibilityOffIcon : visibilityOnIcon);
        toggleWebInputButton.setToolTipText((hidden ? "Show " : "Hide ") + siteName + " input area");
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
