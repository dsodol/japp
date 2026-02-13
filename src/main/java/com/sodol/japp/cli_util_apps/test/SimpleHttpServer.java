package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SimpleHttpServer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final int PORT = 8080;

    private static ServerSocket serverSocket;
    private static ExecutorService executor;
    private static volatile boolean running = true;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, SimpleHttpServer.class, Level.TRACE);
        log.info("PID: {}", ProcessHandle.current().pid());

        startServer();

        log.info("Startup complete");

        while (running) {
            try {
                Socket client = serverSocket.accept();
                executor.submit(new RequestHandler(client));
            } catch (SocketTimeoutException e) {
                // Expected, allows checking running flag
            } catch (IOException e) {
                if (running) {
                    log.error("Accept error: {}", e.getMessage());
                }
            }
        }

        stopServer();
        log.info("Server stopped");
    }

    private static void startServer() throws IOException {
        serverSocket = new ServerSocket(PORT);
        serverSocket.setSoTimeout(100); // Allow periodic check of running flag
        executor = Executors.newFixedThreadPool(4);
        log.info("HTTP server started on port {} (all interfaces)", PORT);
    }

    private static void stopServer() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                log.error("Error closing server socket: {}", e.getMessage());
            }
            serverSocket = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    private static class RequestHandler implements Runnable {
        private final Socket client;

        RequestHandler(Socket client) {
            this.client = client;
        }

        @Override
        public void run() {
            String clientAddr = client.getRemoteSocketAddress().toString();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();

            try {
                client.setSoTimeout(5000); // 5 second read timeout
                InputStream in = client.getInputStream();
                OutputStream out = client.getOutputStream();

                // Read raw bytes until we get double CRLF (end of headers) or timeout
                int b;
                while ((b = in.read()) != -1) {
                    buffer.write(b);
                    // Check for \r\n\r\n (end of headers)
                    if (b == '\n' && buffer.size() >= 4) {
                        byte[] data = buffer.toByteArray();
                        int len = data.length;
                        if (len >= 4 && data[len - 4] == '\r' && data[len - 3] == '\n'
                                && data[len - 2] == '\r' && data[len - 1] == '\n') {
                            break;
                        }
                    }
                    // Safety limit: 64KB max
                    if (buffer.size() > 65536) {
                        break;
                    }
                }

                byte[] rawData = buffer.toByteArray();

                if (rawData.length == 0) {
                    log.trace(">>> EMPTY from {}", clientAddr);
                    return;
                }

                // Log raw request
                String rawStr = new String(rawData, StandardCharsets.UTF_8);
                String displayStr = rawStr.replace("\r\n", "\n    ").replace("\r", "\\r").trim();
                log.trace(">>> {} bytes from {}\n    {}", rawData.length, clientAddr, displayStr);

                // Parse first line to route
                String firstLine = rawStr.split("\r?\n")[0];
                String[] parts = firstLine.split(" ");
                if (parts.length < 2) {
                    sendResponse(out, 400, "Bad Request", "text/plain");
                    log.trace("<<< 400 (INVALID REQUEST)");
                    return;
                }

                String path = parts[1];

                // Route to handler
                switch (path) {
                    case "/status" -> handleStatus(out);
                    case "/shutdown" -> handleShutdown(out);
                    default -> handleRoot(out);
                }

            } catch (SocketTimeoutException e) {
                // Log whatever we got before timeout
                byte[] partial = buffer.toByteArray();
                if (partial.length > 0) {
                    String formatted = formatBytes(partial);
                    log.trace(">>> TIMEOUT from {} (partial: {} bytes)\n    {}", clientAddr, partial.length, formatted);
                } else {
                    log.trace(">>> TIMEOUT from {} (no data)", clientAddr);
                }
            } catch (IOException e) {
                log.trace(">>> ERROR from {}: {}", clientAddr, e.getMessage());
            } finally {
                try {
                    client.close();
                } catch (IOException e) {
                    // Ignore
                }
            }
        }
    }

    private static String formatBytes(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (byte b : data) {
            if (b >= 32 && b < 127) {
                sb.append((char) b);
            } else if (b == '\r') {
                sb.append("\\r");
            } else if (b == '\n') {
                sb.append("\\n\n    ");
            } else if (b == '\t') {
                sb.append("\\t");
            } else {
                sb.append(String.format("\\x%02X", b & 0xFF));
            }
        }
        return sb.toString().trim();
    }

    private static void handleRoot(OutputStream out) throws IOException {
        String body = "Hello from SimpleHttpServer";
        sendResponse(out, 200, body, "text/plain");
        log.trace("<<< 200 ({} bytes)", body.length());
    }

    private static void handleStatus(OutputStream out) throws IOException {
        String body = "{\"status\":\"running\",\"port\":" + PORT + "}";
        sendResponse(out, 200, body, "application/json");
        log.trace("<<< 200 ({} bytes)", body.length());
    }

    private static void handleShutdown(OutputStream out) throws IOException {
        String body = "{\"status\":\"shutting_down\"}";
        sendResponse(out, 200, body, "application/json");
        log.trace("<<< 200 ({} bytes)", body.length());
        log.info("Shutdown requested");
        running = false;
    }

    private static void sendResponse(OutputStream out, int code, String body, String contentType) throws IOException {
        String status = switch (code) {
            case 200 -> "OK";
            case 400 -> "Bad Request";
            case 404 -> "Not Found";
            case 500 -> "Internal Server Error";
            default -> "Unknown";
        };

        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
        String response = "HTTP/1.1 " + code + " " + status + "\r\n" +
                "Content-Type: " + contentType + "\r\n" +
                "Content-Length: " + bodyBytes.length + "\r\n" +
                "Connection: close\r\n" +
                "\r\n";

        out.write(response.getBytes(StandardCharsets.UTF_8));
        out.write(bodyBytes);
        out.flush();
    }
}
