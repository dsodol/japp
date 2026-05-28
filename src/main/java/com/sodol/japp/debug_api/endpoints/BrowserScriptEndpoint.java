package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.DebuggableFrame;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.function.Supplier;

/**
 * POST /api/browser/script - execute JavaScript in embedded browser.
 * Requires a DebuggableFrame supplier to be configured.
 * Request body: {"script": "..."}
 * Returns the script execution result.
 */
public class BrowserScriptEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            if (!root.has("script")) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("Missing 'script' parameter"));
                return;
            }
            String script = root.get("script").asText();

            // Run on this HTTP worker thread, NOT the SWT UI thread. The frame's
            // executeScript launches the async WebView2 call on the UI thread and
            // blocks this worker thread on its result, so the UI thread stays free
            // to deliver the WebView2 completion. Waiting on the UI thread here
            // (the old syncExec) would deadlock against the async backend.
            Supplier<DebuggableFrame> supplier = DebugApiUtils.getDebuggableFrameSupplier();
            if (supplier == null) {
                HttpHelpers.sendResponse(exchange, 200, HttpHelpers.errorResponse("No debuggable frame configured"));
                return;
            }

            DebuggableFrame frame = supplier.get();
            if (frame == null) {
                HttpHelpers.sendResponse(exchange, 200, HttpHelpers.errorResponse("Debuggable frame not available"));
                return;
            }

            String response;
            try {
                Object scriptResult = frame.executeScript(script);
                var data = new java.util.LinkedHashMap<String, Object>();
                data.put("result", scriptResult);
                response = HttpHelpers.successResponse(data);
            } catch (Exception e) {
                log.error("Script execution failed: {}", e.getMessage(), e);
                response = HttpHelpers.errorResponse("Script execution failed: " + e.getMessage());
            }

            HttpHelpers.sendResponse(exchange, 200, response);
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
