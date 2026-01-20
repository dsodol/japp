package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.infra.windows.User32;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicLong;

/**
 * POST /api/window/activate - bring window to foreground.
 * Uses Windows API SetForegroundWindow to properly activate from any context.
 * If a modal dialog is open, activates the dialog instead of the main window.
 */
public class WindowActivateEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        Display display = app.getDisplay();
        Shell shell = app.getShell();
        AtomicReference<String> result = new AtomicReference<>();
        AtomicLong hwndRef = new AtomicLong();

        // Get HWND from display thread
        display.syncExec(() -> {
            Shell targetShell = DebugApiUtils.getActiveShell(app);
            if (targetShell == null || targetShell.isDisposed()) {
                result.set(HttpHelpers.errorResponse("Shell is disposed"));
                return;
            }
            hwndRef.set(targetShell.handle);
        });

        if (result.get() != null) {
            HttpHelpers.sendResponse(exchange, 200, result.get());
            return;
        }

        // Use Windows API to activate (works even when another app is in foreground)
        long hwnd = hwndRef.get();
        MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
        User32.ActivateWindow(hwndSeg);

        // Verify activation
        display.syncExec(() -> {
            Shell activeShell = display.getActiveShell();
            boolean active = (activeShell == shell);
            if (!active && activeShell != null) {
                for (Shell child : shell.getShells()) {
                    if (activeShell == child) {
                        active = true;
                        break;
                    }
                }
            }
            log.debug("Window activated via User32 (hwnd={}), active={}", hwnd, active);
            result.set(HttpHelpers.successResponse(java.util.Map.of("activated", true, "active", active)));
        });

        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
