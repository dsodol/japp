package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GET /api/status - check if app is responsive.
 */
public class StatusEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;
        new DebugApiUtils().ensureCursorActivated(app);

        Display display = app.getDisplay();
        Shell shell = app.getShell();
        AtomicReference<String> result = new AtomicReference<>();
        display.syncExec(() -> {
            boolean disposed = shell.isDisposed();
            boolean visible = !disposed && shell.isVisible();
            boolean active = !disposed && display.getActiveShell() == shell;
            result.set(HttpHelpers.successResponse(java.util.Map.of(
                    "alive", true,
                    "visible", visible,
                    "disposed", disposed,
                    "active", active
            )));
        });

        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
