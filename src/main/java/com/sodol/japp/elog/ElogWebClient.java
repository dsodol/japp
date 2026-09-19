package com.sodol.japp.elog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * HTTP client of the ElogIdeWeb language service (elog_ide project, docs/ElogIdeWeb.md). The SWT
 * editor keeps its buffers and files; this client sends texts and gets analysis, assistance and
 * check reports back as the neutral records of this package. Every call is asynchronous and
 * completes on the HTTP client's threads; callers hop to the SWT thread themselves. A refused
 * request completes with {@link ApiException}; an unreachable server with an {@link IOException}
 * cause, which callers treat as "engine down".
 */
public final class ElogWebClient {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** The server refused the request: HTTP status and its message. */
    public static final class ApiException extends RuntimeException {
        public final int status;

        public ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final Supplier<String> baseUrl;

    /** @param baseUrl the server root without a trailing slash, read on every call so an option change applies at once */
    public ElogWebClient(Supplier<String> baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String url() { return baseUrl.get(); }

    // =========================================================================
    // Routes
    // =========================================================================

    /** The whole status: engines with grammar and index revisions, projects with status, documents, default syslib. */
    public CompletableFuture<JsonNode> status() {
        return get("/api/status");
    }

    public CompletableFuture<Analysis> analyze(Path path, String projectId, String text) {
        return analyze("", path, projectId, text);
    }

    /** {@code version} empty means the engine of the document's project; otherwise the versioned route, {@code latest} allowed. */
    public CompletableFuture<Analysis> analyze(String version, Path path, String projectId, String text) {
        return analyze(version, path, projectId, text, "", Map.of());
    }

    /**
     * {@code diagnostics} is {@code syntax} (or empty), {@code keywords} or {@code names}: what the answer's findings
     * cover; {@code buffers} are the caller's other unsaved texts, consulted for names.
     */
    public CompletableFuture<Analysis> analyze(String version, Path path, String projectId, String text, String diagnostics,
                                               Map<Path, String> buffers) {
        ObjectNode body = JSON.createObjectNode();
        if (path != null) body.put("path", path.toString());
        if (!projectId.isEmpty()) body.put("project", projectId);
        body.put("text", text);
        if (diagnostics != null && !diagnostics.isEmpty()) body.put("diagnostics", diagnostics);
        putBuffers(body, buffers);
        return post(versioned(version, "/analyze"), body).thenApply(ElogWebClient::parseAnalysis);
    }

    public CompletableFuture<AssistResult> assist(Path path, String text, String kind, int offset, String projectId,
                                                  Map<Path, String> buffers) {
        return assist("", path, text, kind, offset, projectId, buffers);
    }

    public CompletableFuture<AssistResult> assist(String version, Path path, String text, String kind, int offset,
                                                  String projectId, Map<Path, String> buffers) {
        ObjectNode body = JSON.createObjectNode();
        if (path != null) body.put("path", path.toString());
        body.put("text", text);
        body.put("kind", kind);
        body.put("offset", offset);
        if (!projectId.isEmpty()) body.put("project", projectId);
        putBuffers(body, buffers);
        return post(versioned(version, "/assist"), body).thenApply(ElogWebClient::parseAssist);
    }

    private static String versioned(String version, String route) {
        return version == null || version.isEmpty() ? "/api" + route : "/api/" + version + route;
    }

    public CompletableFuture<CheckReport> checkDocument(Path path, String text, String projectId, Map<Path, String> buffers) {
        ObjectNode body = JSON.createObjectNode();
        body.put("path", path.toString());
        body.put("text", text);
        if (!projectId.isEmpty()) body.put("project", projectId);
        putBuffers(body, buffers);
        return post("/api/check", body).thenApply(ElogWebClient::parseReport);
    }

    /** {@code version} empty means the project's engine; otherwise the versioned route. */
    public CompletableFuture<CheckReport> checkProject(String projectId, boolean includeSyslib, String version,
                                                       Map<Path, String> buffers) {
        ObjectNode body = JSON.createObjectNode();
        body.put("project", projectId);
        body.put("includeSyslib", includeSyslib);
        putBuffers(body, buffers);
        String route = version.isEmpty() ? "/api/check" : "/api/" + version + "/check";
        return post(route, body).thenApply(ElogWebClient::parseReport);
    }

    /** Run the reasoning of the document's engine over it as typed. The answer is the service's run report; a run may take minutes. */
    public CompletableFuture<JsonNode> run(Path path, String text, String projectId, Map<Path, String> buffers, Map<String, String> settings) {
        return postLong("/api/run", sourceBody(path, text, projectId, buffers, settings));
    }

    /** Start a debugged run (elog_ide docs/plato_debugger_plan.md). Nothing is evaluated yet; the answer names the session. */
    public CompletableFuture<JsonNode> debugStart(Path path, String text, String projectId, Map<Path, String> buffers,
                                                  Map<String, String> settings) {
        return postLong("/api/debug/start", sourceBody(path, text, projectId, buffers, settings));
    }

    /** One command to a debugged run: step, mine, until, continue, end, state, stop. It runs for a time slice and answers. */
    public CompletableFuture<JsonNode> debug(String session, String command, Map<String, String> args) {
        ObjectNode body = JSON.createObjectNode();
        body.put("session", session);
        body.put("command", command);
        ObjectNode values = body.putObject("args");
        for (Map.Entry<String, String> entry : args.entrySet()) values.put(entry.getKey(), entry.getValue());
        return postLong("/api/debug", body);
    }

    private static ObjectNode sourceBody(Path path, String text, String projectId, Map<Path, String> buffers, Map<String, String> settings) {
        ObjectNode body = JSON.createObjectNode();
        body.put("path", path.toString());
        body.put("text", text);
        if (!projectId.isEmpty()) body.put("project", projectId);
        putBuffers(body, buffers);
        ObjectNode values = body.putObject("settings");
        for (Map.Entry<String, String> entry : settings.entrySet()) values.put(entry.getKey(), entry.getValue());
        return body;
    }

    public CompletableFuture<JsonNode> reindex() {
        return post("/api/reindex", JSON.createObjectNode());
    }

    public CompletableFuture<JsonNode> reloadGrammar() {
        return post("/api/grammar/reload", JSON.createObjectNode());
    }

    private static void putBuffers(ObjectNode body, Map<Path, String> buffers) {
        if (buffers == null || buffers.isEmpty()) return;
        ObjectNode node = body.putObject("buffers");
        for (Map.Entry<Path, String> entry : buffers.entrySet()) node.put(entry.getKey().toString(), entry.getValue());
    }

    // =========================================================================
    // Transport
    // =========================================================================

    private CompletableFuture<JsonNode> get(String route) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url() + route)).timeout(TIMEOUT).GET().build();
        return send(request, route);
    }

    private CompletableFuture<JsonNode> post(String route, ObjectNode body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url() + route)).timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        return send(request, route);
    }

    /** For the routes that reason (run, debug): the syslib alone takes seconds to load, a whole run can take minutes. */
    private CompletableFuture<JsonNode> postLong(String route, ObjectNode body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url() + route)).timeout(Duration.ofMinutes(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        return send(request, route);
    }

    /** Unwraps the server envelope: the {@code data} node on success, ApiException on a refused request. */
    private static CompletableFuture<JsonNode> send(HttpRequest request, String route) {
        log.trace("{} {}", request.method(), route);
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenApply(response -> {
            JsonNode envelope;
            try {
                envelope = JSON.readTree(response.body());
            } catch (IOException ex) {
                throw new ApiException(response.statusCode(), "Invalid response from ElogIdeWeb: " + response.body());
            }
            if (response.statusCode() != 200 || !envelope.path("success").asBoolean()) {
                throw new ApiException(response.statusCode(), envelope.path("error").asText("Request failed"));
            }
            return envelope.path("data");
        });
    }

    /** True when the failure of a call means the server is not there, as opposed to a refused request. */
    public static boolean isUnreachable(Throwable failure) {
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof ApiException) return false;
            if (cause instanceof IOException) return true;
            cause = cause.getCause();
        }
        return false;
    }

    /** The message of a failed call for a status line: the server's message, or "unreachable". */
    public String describe(Throwable failure) {
        if (isUnreachable(failure)) return "ElogIdeWeb unreachable at " + url();
        Throwable cause = failure;
        while (cause.getCause() != null && !(cause instanceof ApiException)) cause = cause.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    // =========================================================================
    // Parsing the neutral records
    // =========================================================================

    static Analysis parseAnalysis(JsonNode node) {
        List<Analysis.Span> spans = new ArrayList<>();
        for (JsonNode span : node.path("spans")) spans.add(new Analysis.Span(span.get(0).asInt(), span.get(1).asInt(), span.get(2).asText()));
        List<Analysis.Range> ranges = new ArrayList<>();
        for (JsonNode range : node.path("ranges")) ranges.add(new Analysis.Range(range.get(0).asInt(), range.get(1).asInt()));
        Map<Integer, Integer> pairs = new LinkedHashMap<>();
        node.path("pairs").fields().forEachRemaining(entry -> pairs.put(Integer.parseInt(entry.getKey()), entry.getValue().asInt()));
        List<Analysis.Issue> issues = new ArrayList<>();
        for (JsonNode issue : node.path("issues")) {
            issues.add(new Analysis.Issue(issue.path("start").asInt(), issue.path("end").asInt(), issue.path("message").asText("")));
        }
        List<Analysis.Finding> findings = new ArrayList<>();
        for (JsonNode finding : node.path("findings")) {
            findings.add(new Analysis.Finding(finding.path("start").asInt(), finding.path("end").asInt(),
                    finding.path("category").asText(""), finding.path("severity").asText("error"), finding.path("message").asText("")));
        }
        String error = node.hasNonNull("error") ? node.path("error").asText() : null;
        return new Analysis(List.copyOf(spans), List.copyOf(ranges), Map.copyOf(pairs), List.copyOf(issues), List.copyOf(findings), error);
    }

    static AssistResult parseAssist(JsonNode node) {
        List<AssistResult.Item> items = new ArrayList<>();
        for (JsonNode item : node.path("items")) {
            boolean navigable = item.path("canNavigate").asBoolean();
            items.add(new AssistResult.Item(item.path("label").asText(""), item.path("insertText").asText(""),
                    item.path("detail").asText(""), navigable ? Path.of(item.path("file").asText()) : null,
                    item.path("start").asInt(), item.path("end").asInt(), item.path("line").asInt()));
        }
        return new AssistResult(node.path("kind").asText(""), node.path("from").asInt(), node.path("to").asInt(),
                node.path("message").asText(""), List.copyOf(items));
    }

    static CheckReport parseReport(JsonNode node) {
        List<CheckReport.Finding> findings = new ArrayList<>();
        for (JsonNode finding : node.path("findings")) {
            String file = finding.path("file").asText("");
            findings.add(new CheckReport.Finding(file.isEmpty() ? null : Path.of(file), finding.path("line").asInt(),
                    finding.path("column").asInt(), finding.path("category").asText(""), finding.path("severity").asText(""),
                    finding.path("message").asText("")));
        }
        String file = node.path("file").asText("");
        return new CheckReport(node.path("engine").asText(""), node.path("title").asText(""), node.path("files").asInt(),
                node.path("syslibIncluded").asBoolean(), node.path("single").asBoolean(), file.isEmpty() ? null : Path.of(file),
                node.path("millis").asLong(), List.copyOf(findings));
    }

    /** The service state that changes a document's meaning, excluding routine index progress. */
    public record AnalysisContext(long processId, String defaultEngine, String latestEngine, List<Project> projects) {}

    public static AnalysisContext analysisContext(JsonNode status) {
        List<Project> projects = new ArrayList<>();
        for (JsonNode node : status.path("projects")) {
            List<Path> roots = new ArrayList<>();
            for (JsonNode root : node.path("roots")) roots.add(Path.of(root.asText()));
            String library = node.path("effectiveSyslib").asText("");
            projects.add(new Project(node.path("id").asText(), node.path("name").asText(), roots,
                    library.isEmpty() ? null : Path.of(library), node.path("engine").asText()));
        }
        return new AnalysisContext(status.path("pid").asLong(), status.path("defaultEngine").asText(""),
                status.path("latestEngine").asText(""), List.copyOf(projects));
    }

    /** Registered engine versions from a status response, default first. */
    public static List<EngineInfo> engines(JsonNode status) {
        List<EngineInfo> result = new ArrayList<>();
        for (JsonNode engine : status.path("engines")) {
            result.add(new EngineInfo(engine.path("version").asText(""), engine.path("description").asText(""),
                    engine.path("default").asBoolean(), engine.path("latest").asBoolean(), engine.path("grammarStatus").asText(""),
                    engine.path("grammarLoaded").asBoolean(), engine.path("grammarRevision").asLong(),
                    engine.path("indexRevision").asLong()));
        }
        return List.copyOf(result);
    }

    /** {@code isLatest} marks the engine the {@code latest} alias resolves to: the last registered one. */
    public record EngineInfo(String version, String description, boolean isDefault, boolean isLatest, String grammarStatus,
                             boolean grammarLoaded, long grammarRevision, long indexRevision) {}
}
