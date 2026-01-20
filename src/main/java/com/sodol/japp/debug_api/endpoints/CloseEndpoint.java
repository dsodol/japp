package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.widgets.Shell;

import java.io.IOException;

/**
 * POST /api/close - close the application.
 */
public class CloseEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        HttpHelpers.sendResponse(exchange, 200,
                HttpHelpers.successResponse(java.util.Map.of("closing", true)));

        Shell shell = app.getShell();
        app.getDisplay().asyncExec(() -> {
            if (!shell.isDisposed()) {
                shell.close();
            }
        });
    }
}
