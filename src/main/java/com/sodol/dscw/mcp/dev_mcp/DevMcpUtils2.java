package com.sodol.dscw.mcp.dev_mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

public class DevMcpUtils2 {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Parsed command-line configuration.
     */
    public record Config(
            String workingDirectory,
            boolean useStdio,
            boolean useHttp,
            boolean connectToProxy,
            int port,
            List<String> roots
    ) {}

    /**
     * Parse command-line arguments.
     * Exits with error message if --wd is missing.
     *
     * @param args Command-line arguments
     * @return Parsed configuration
     */
    public static Config parseArgs(String[] args) {
        boolean useStdio = false;
        boolean useHttp = false;
        boolean connectToProxy = false;
        int port = getEnvInt("DEV_MCP_PORT", 8081);
        String workingDirectory = null;
        List<String> roots = new ArrayList<>();

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--wd" -> {
                    if (i + 1 < args.length) {
                        workingDirectory = args[++i];
                    } else {
                        log.error("--wd requires a value");
                        System.err.println("--wd requires a value");
                        System.exit(1);
                    }
                }
                case "--stdio" -> useStdio = true;
                case "--http" -> useHttp = true;
                case "--connect-to-proxy" -> {
                    connectToProxy = true;
                    useHttp = true;  // Proxy registration requires HTTP
                }
                case "--port" -> {
                    if (i + 1 < args.length) {
                        port = Integer.parseInt(args[++i]);
                    } else {
                        log.error("--port requires a value");
                        System.err.println("--port requires a value");
                        System.exit(1);
                    }
                }
                case "--help", "-h" -> {
                    printUsage();
                    System.exit(0);
                }
                default -> {
                    if (arg.startsWith("-")) {
                        log.error("Unknown option: {}", arg);
                        System.err.println("Unknown option: " + arg);
                        printUsage();
                        System.exit(1);
                    }
                    roots.add(arg);
                }
            }
        }

        // --wd is required
        if (workingDirectory == null) {
            log.error("--wd <path> is required");
            System.err.println("Error: --wd <path> is required");
            printUsage();
            System.exit(1);
        }

        // Default to stdio if no transport specified
        if (!useStdio && !useHttp) {
            useStdio = true;
        }

        // Default to working directory if no roots specified
        if (roots.isEmpty()) {
            roots.add(workingDirectory);
        }

        log.info("Parsed MCP config: wd={}, stdio={}, http={}, port={}, roots={}", workingDirectory, useStdio, useHttp, port, roots);
        return new Config(workingDirectory, useStdio, useHttp, connectToProxy, port, roots);
    }

    /**
     * Print usage information to stderr.
     */
    public static void printUsage() {
        System.err.println("Usage: DevMcp --wd <path> [options] [roots...]");
        System.err.println();
        System.err.println("Required:");
        System.err.println("  --wd PATH            Working directory (required)");
        System.err.println();
        System.err.println("Options:");
        System.err.println("  --stdio              Run stdio message loop (for Claude Code)");
        System.err.println("  --http               Start HTTP server");
        System.err.println("  --connect-to-proxy   Register with Mayak proxy (implies --http)");
        System.err.println("  --port PORT          HTTP server port (default: 8081)");
        System.err.println("  --help, -h           Show this help");
        System.err.println();
        System.err.println("Environment:");
        System.err.println("  DEV_MCP_PORT          HTTP port (default: 8081)");
        System.err.println("  DEV_MCP_PROXY_URL     Proxy URL (default: http://localhost:8080)");
        System.err.println("  DEV_MCP_PROXY_SECRET  Proxy secret (default: secret)");
        System.err.println();
        System.err.println("Examples:");
        System.err.println("  DevMcp --wd C:\\project --stdio");
        System.err.println("  DevMcp --wd C:\\project --stdio C:\\project C:\\docs");
        System.err.println("  DevMcp --wd C:\\project --http C:\\project C:\\docs");
    }

    /**
     * Get environment variable or default value.
     */
    public static String getEnvOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value != null && !value.isEmpty() ? value : defaultValue;
    }

    /**
     * Get environment variable as integer or default value.
     */
    public static int getEnvInt(String name, int defaultValue) {
        String value = System.getenv(name);
        if (value != null && !value.isEmpty()) {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    /**
     * Create DevMcpSettings from parsed configuration.
     *
     * @param config Parsed configuration
     * @return Settings instance with values from config
     */
    public static DevMcpSettingsCfg createSettings(Config config) {
        final int port = config.port();
        final boolean connectToProxy = config.connectToProxy();
        log.info("MCP settings: port={}, standalone={}", port, !connectToProxy);

        return new DevMcpSettingsCfg() {
            @Override
            public int getMcpPort() {
                return port;
            }

            @Override
            public boolean isStandaloneMode() {
                return !connectToProxy;
            }

            @Override
            public String getProxyUrl() {
                return getEnvOrDefault("DEV_MCP_PROXY_URL", "http://localhost:8080");
            }

            @Override
            public String getBackendName() {
                return "devmcp";
            }

            @Override
            public String getProxySecret() {
                return getEnvOrDefault("DEV_MCP_PROXY_SECRET", "secret");
            }

            @Override
            public boolean isAuthEnabled() {
                return false;  // No auth for local dev server
            }
        };
    }
    /**
     * Initialize logging for an MCP server.
     * Uses in-memory buffer first to prevent any console output before file logging is ready.
     * This is critical for stdio MCP servers where stdout is the JSON-RPC channel.
     *
     * @param config Parsed configuration (provides working directory)
     * @param clazz  The server class (for log file naming)
     */
    public static void initLogging(Config config, Class<?> clazz) {
        // Stage 0: Capture early logs in UIAppender buffer (no console output)
        AppLogger.initializeUIAppenderOnly();
        // Stage 1: File logging (flushes UIAppender buffer to file automatically)
        AppLogger.initialize(Path.of(config.workingDirectory()), clazz);
        // Log PID
        log.info("PID: {}", ProcessHandle.current().pid());
    }

    /**
     * Run stdio loop with custom message handler. Blocks until stdin closes.
     * <p>
     * Features:
     * - Blocking readLine() from stdin
     * - Daemon monitor thread logs idle time every 10 seconds
     * - Captures stdout for JSON-RPC, redirects System.out to stderr
     * - Handles JSON parsing/serialization internally
     *
     * @param handler Takes parsed JsonNode request, returns JsonNode response (or null for notifications)
     */
    public static void runStdioLoopWithHandler(Function<JsonNode, JsonNode> handler) {
        // Capture stdout for JSON-RPC responses. Wrap FileDescriptor.out with a UTF-8
        // PrintStream so non-ASCII codepoints survive the wire (Windows System.out
        // defaults to the OS console codepage and mangles them to '?').
        PrintStream stdout = new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        System.setOut(System.err);

        AtomicLong lastInputTime = new AtomicLong(System.currentTimeMillis());

        // Start monitor thread
        Thread monitor = new Thread(() -> {
            while (!Thread.interrupted()) {
                try {
                    Thread.sleep(10_000);
                    long idleMs = System.currentTimeMillis() - lastInputTime.get();
                    log.trace("Listening on stdin, idle {}s", idleMs / 1000);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }, "stdio-monitor");
        monitor.setDaemon(true);
        monitor.start();
        log.debug("Monitor thread started (10s interval)");

        log.info("Stdio loop starting, listening on stdin...");

        ObjectMapper json = new ObjectMapper();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                lastInputTime.set(System.currentTimeMillis());

                if (line.trim().isEmpty()) {
                    continue;
                }

                log.trace("IN: {}", line);

                try {
                    JsonNode request = json.readTree(line);
                    JsonNode response = handler.apply(request);
                    if (response != null) {
                        String responseStr = json.writeValueAsString(response);
                        log.trace("OUT: {}", responseStr);
                        stdout.println(responseStr);
                        stdout.flush();
                    }
                } catch (Exception e) {
                    log.error("Error handling message: {}", e.getMessage(), e);
                }
            }

            log.info("Stdin closed, stdio loop ending");

        } catch (Exception e) {
            log.error("Fatal stdio error: {}", e.getMessage(), e);
        }
    }

}
