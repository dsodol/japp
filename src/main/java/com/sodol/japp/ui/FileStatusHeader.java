package com.sodol.japp.ui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Header bar showing file status: last modified timestamp and reload indicator.
 *
 * Layout: [indicator] [spacer] [timestamp]
 *
 * The indicator is a small red circle that flashes briefly when file is reloaded.
 * The timestamp shows when the file was last modified on disk.
 */
public class FileStatusHeader extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int FLASH_DURATION = 5000;  // 5 seconds
    private static final int SPIN_INTERVAL = 150;   // Animation frame interval
    private static final String[] SPIN_FRAMES = {"◐", "◓", "◑", "◒"};  // Rotating circle
    private static final int REFRESH_INTERVAL = 30000;  // 30 seconds
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Label indicator;
    private final Label timestampLabel;
    private final Color normalBackground;
    private Color blueColor;
    private boolean flashing;
    private int spinFrame;

    // For self-refreshing relative time
    private long lastModifiedMillis;
    private String dateTimeString;
    private boolean refreshTimerRunning;

    public FileStatusHeader(Composite parent) {
        super(parent, SWT.NONE);

        normalBackground = parent.getBackground();
        blueColor = new Color(50, 120, 200);

        GridLayout layout = new GridLayout(3, false);
        layout.marginHeight = 2;
        layout.marginWidth = 4;
        layout.horizontalSpacing = 6;
        setLayout(layout);

        // Indicator (animated spinner, initially hidden)
        indicator = new Label(this, SWT.NONE);
        indicator.setText(SPIN_FRAMES[0]);
        indicator.setForeground(blueColor);
        indicator.setVisible(false);
        GridData indicatorGd = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        indicatorGd.widthHint = 16;
        indicator.setLayoutData(indicatorGd);

        // Spacer
        Label spacer = new Label(this, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Timestamp label (right-aligned)
        timestampLabel = new Label(this, SWT.NONE);
        timestampLabel.setText("");
        GridData timestampGd = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        timestampLabel.setLayoutData(timestampGd);

        // Cleanup on dispose
        addDisposeListener(e -> {
            stopRefreshTimer();
            if (blueColor != null && !blueColor.isDisposed()) {
                blueColor.dispose();
            }
        });
    }

    /**
     * Update the timestamp to show file's last modified time.
     * Call this when file is loaded or reloaded.
     * Starts internal timer to refresh relative time periodically.
     *
     * @param file the file to get modification time from
     */
    public void updateTimestamp(Path file) {
        if (isDisposed()) {
            return;
        }

        if (file == null || !Files.exists(file)) {
            stopRefreshTimer();
            lastModifiedMillis = 0;
            dateTimeString = null;
            timestampLabel.setText("");
            layout();
            return;
        }

        try {
            lastModifiedMillis = Files.getLastModifiedTime(file).toMillis();
            Instant instant = Instant.ofEpochMilli(lastModifiedMillis);
            LocalDateTime modifiedTime = LocalDateTime.ofInstant(instant, ZoneId.systemDefault());

            dateTimeString = modifiedTime.format(DATE_TIME_FORMAT);
            refreshTimestampLabel();
            startRefreshTimer();

            log.trace("Updated timestamp for {}: {}", file.getFileName(), dateTimeString);
        } catch (Exception e) {
            log.warn("Failed to get modification time for {}: {}", file, e.getMessage());
            stopRefreshTimer();
            lastModifiedMillis = 0;
            dateTimeString = null;
            timestampLabel.setText("");
            layout();
        }
    }

    /**
     * Refresh the timestamp label with current relative time.
     */
    private void refreshTimestampLabel() {
        if (isDisposed() || dateTimeString == null) {
            return;
        }

        String relative = formatRelativeTime(lastModifiedMillis);
        timestampLabel.setText("File updated: " + dateTimeString + " (" + relative + ")");
        layout();
    }

    /**
     * Start the internal timer to refresh relative time periodically.
     */
    private void startRefreshTimer() {
        if (refreshTimerRunning || isDisposed()) {
            return;
        }

        refreshTimerRunning = true;
        scheduleRefresh();
    }

    /**
     * Schedule next refresh tick.
     */
    private void scheduleRefresh() {
        if (!refreshTimerRunning || isDisposed()) {
            return;
        }

        getDisplay().timerExec(REFRESH_INTERVAL, () -> {
            if (!isDisposed() && refreshTimerRunning) {
                refreshTimestampLabel();
                scheduleRefresh();  // Schedule next tick
            }
        });
    }

    /**
     * Stop the refresh timer.
     */
    private void stopRefreshTimer() {
        refreshTimerRunning = false;
    }

    /**
     * Format a relative time string like "5 minutes ago", "2 hours ago", etc.
     */
    private String formatRelativeTime(long timestampMillis) {
        long now = System.currentTimeMillis();
        long diffMillis = now - timestampMillis;

        if (diffMillis < 0) {
            return "in the future";
        }

        long seconds = diffMillis / 1000;
        if (seconds < 60) {
            return seconds == 1 ? "1 second ago" : seconds + " seconds ago";
        }

        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes == 1 ? "1 minute ago" : minutes + " minutes ago";
        }

        long hours = minutes / 60;
        if (hours < 24) {
            return hours == 1 ? "1 hour ago" : hours + " hours ago";
        }

        long days = hours / 24;
        if (days < 30) {
            return days == 1 ? "1 day ago" : days + " days ago";
        }

        long months = days / 30;
        if (months < 12) {
            return months == 1 ? "1 month ago" : months + " months ago";
        }

        long years = months / 12;
        return years == 1 ? "1 year ago" : years + " years ago";
    }

    /**
     * Show animated spinner indicator for 5 seconds.
     * Call this when file change is detected and reloaded.
     */
    public void flashReloadIndicator() {
        if (isDisposed() || flashing) {
            return;
        }

        flashing = true;
        spinFrame = 0;
        indicator.setText(SPIN_FRAMES[0]);
        indicator.setVisible(true);
        layout();
        log.trace("Starting reload animation");

        Display display = getDisplay();
        long startTime = System.currentTimeMillis();

        // Animation loop
        Runnable animator = new Runnable() {
            @Override
            public void run() {
                if (isDisposed() || !flashing) return;

                long elapsed = System.currentTimeMillis() - startTime;
                if (elapsed >= FLASH_DURATION) {
                    // Stop animation
                    indicator.setVisible(false);
                    flashing = false;
                    layout();
                    return;
                }

                // Advance frame
                spinFrame = (spinFrame + 1) % SPIN_FRAMES.length;
                indicator.setText(SPIN_FRAMES[spinFrame]);

                // Schedule next frame
                display.timerExec(SPIN_INTERVAL, this);
            }
        };

        display.timerExec(SPIN_INTERVAL, animator);
    }

    /**
     * Clear the display (e.g., when no file is loaded).
     */
    public void clear() {
        if (isDisposed()) {
            return;
        }

        stopRefreshTimer();
        lastModifiedMillis = 0;
        dateTimeString = null;
        timestampLabel.setText("");
        indicator.setVisible(false);
        flashing = false;
        layout();
    }
}
