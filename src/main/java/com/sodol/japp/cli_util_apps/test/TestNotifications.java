package com.sodol.japp.cli_util_apps.test;

import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.ToastNotification;
import com.sodol.infra.windows.TrayNotify;
import com.sodol.infra.windows.WinRT;
import ch.qos.logback.classic.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Test utility for Windows notifications (toast and tray).
 *
 * Usage:
 *   java TestNotifications.java toast       - Test toast notification
 *   java TestNotifications.java winrt       - Test WinRT initialization
 */
public class TestNotifications {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, TestNotifications.class, Level.DEBUG);

        log.info("TestNotifications starting");

        String command = args.length > 0 ? args[0] : "toast";

        switch (command) {
            case "toast" -> testToast();
            case "winrt" -> testWinRT();
            case "traynotify" -> testTrayNotify();
            default -> {
                log.info("Unknown command: {}", command);
                log.info("Available commands: toast, winrt, traynotify");
            }
        }

        log.info("TestNotifications finished");
    }

    private static void testWinRT() {
        log.info("=== Testing WinRT initialization ===");

        boolean success = WinRT.initialize();
        log.info("WinRT.initialize() returned: {}", success);

        if (success) {
            log.info("WinRT initialized successfully");
            WinRT.uninitialize();
            log.info("WinRT uninitialized");
        } else {
            log.error("WinRT initialization failed");
        }
    }

    private static void testToast() {
        log.info("=== Testing Toast Notification ===");

        // Set AppUserModelID (normally done by BaseApp)
        ToastNotification.setAppUserModelId("com.sodol.japp.TestNotifications");

        log.info("Showing INFO toast...");
        boolean result = ToastNotification.showInfo("Test Title", "This is a test message from Java!");
        log.info("ToastNotification.showInfo() returned: {}", result);

        if (result) {
            log.info("Toast notification sent successfully!");
            log.info("Check Windows Action Center to see the notification.");
        } else {
            log.error("Failed to show toast notification");
        }
    }

    private static void testTrayNotify() {
        log.info("=== Testing TrayNotify (force-visible) ===");
        log.info("This test requires a running app with a tray icon.");
        log.info("TrayNotify API is available but requires TrayItem context.");
        log.info("Test this via the main app by minimizing to tray and calling setTrayForceVisible(true)");
    }
}
