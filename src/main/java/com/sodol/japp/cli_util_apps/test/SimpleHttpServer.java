package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SimpleHttpServer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final int PORT = 8080;

    private static HttpServer server;
    private static ExecutorService executor;
    private static volatile boolean running = true;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, SimpleHttpServer.class, Level.TRACE);
        log.info("PID: {}", ProcessHandle.current().pid());

        startServer();

        log.info("Startup complete");

        while (running) {
            Thread.sleep(100);
        }

        stopServer();
        log.info("Server stopped");
    }

    private static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(PORT), 0);
        executor = Executors.newFixedThreadPool(4);
        server.setExecutor(executor);

        server.createContext("/", SimpleHttpServer::handleRoot);
        server.createContext("/status", SimpleHttpServer::handleStatus);
        server.createContext("/shutdown", SimpleHttpServer::handleShutdown);

        server.start();
        log.info("HTTP server started on port {} (all interfaces)", PORT);
    }

    private static void stopServer() {
        if (server != null) {
            server.stop(1);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private static void logRequest(HttpExchange exchange) {
        StringBuilder sb = new StringBuilder();
        sb.append(">>> ").append(exchange.getRequestMethod())
          .append(" ").append(exchange.getRequestURI())
          .append(" from ").append(exchange.getRemoteAddress());

        for (Map.Entry<String, List<String>> entry : exchange.getRequestHeaders().entrySet()) {
            String name = entry.getKey();
            for (String value : entry.getValue()) {
                sb.append("\n    ").append(name).append(": ").append(value);
            }
        }

        log.trace("{}", sb);
    }

    private static void logResponse(int code, int bodyLength) {
        log.trace("<<< {} ({} bytes)", code, bodyLength);
    }

    private static void handleRoot(HttpExchange exchange) throws IOException {
        logRequest(exchange);

        String response = "Hello from SimpleHttpServer";
        sendResponse(exchange, 200, response, "text/plain");

        logResponse(200, response.length());
    }

    private static void handleStatus(HttpExchange exchange) throws IOException {
        logRequest(exchange);

        String response = "{\"status\":\"running\",\"port\":" + PORT + "}";
        sendResponse(exchange, 200, response, "application/json");

        logResponse(200, response.length());
    }

    private static void handleShutdown(HttpExchange exchange) throws IOException {
        logRequest(exchange);

        String response = "{\"status\":\"shutting_down\"}";
        sendResponse(exchange, 200, response, "application/json");

        logResponse(200, response.length());
        log.info("Shutdown requested");

        running = false;
    }

    private static void sendResponse(HttpExchange exchange, int code, String body, String contentType) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", contentType);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
