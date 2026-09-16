package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.infra.AppLogger;
import com.sodol.japp.core.*;
import com.sodol.japp.elog.*;
import com.sodol.japp.subapps.elog_editor.ElogEditorFrame;
import com.sodol.japp.subapps.elog_editor.ElogEditorSubapp;
import com.sodol.japp.subapps.elog_editor.ElogProjectFrame;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Isolated editor regressions: hidden SWT controls, temporary projects and a local fake service. */
public final class ElogEditorRefreshChecks implements InvocationHandler {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path WORKING = Path.of("C:/Users/dsodo/project/2026/japp");
    private final List<String> report = new ArrayList<>();
    private final List<Font> fonts = new ArrayList<>();
    private final FontDataCfg font = new FontDataCfg();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger replies = new AtomicInteger();
    private final CountDownLatch releaseOld = new CountDownLatch(1);
    private Path temporary;
    private Display display;
    private Shell shell;
    private DSPanel staging;
    private IconCache icons;
    private ElogEditorSubapp subapp;
    private HttpServer server;
    private ExecutorService workers;
    private int failures;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING, ElogEditorRefreshChecks.class, Level.INFO);
        log.info("Startup complete; PID={}", ProcessHandle.current().pid());
        ElogEditorRefreshChecks checks = new ElogEditorRefreshChecks();
        try {
            checks.run();
        } catch (Exception | AssertionError ex) {
            checks.failures++;
            checks.report.add("ERROR " + ex);
            log.error("Editor refresh checks failed", ex);
            throw ex;
        } finally {
            checks.finish();
        }
        if (checks.failures != 0) throw new AssertionError(checks.failures + " checks failed");
    }

    private void run() throws Exception {
        log.trace("Creating isolated project directories");
        temporary = Files.createTempDirectory("elog-editor-refresh-");
        Files.createDirectories(temporary.resolve("source"));
        Files.createDirectories(temporary.resolve("syslib"));
        display = new Display();
        shell = new Shell(display); // Never opened; this check does not display or activate a window.
        Globals.app = (App) Proxy.newProxyInstance(App.class.getClassLoader(), new Class<?>[]{App.class}, this);
        staging = new DSPanel(null, shell, PanelName.STAGING);
        icons = new IconCache(display, WORKING);
        subapp = new ElogEditorSubapp(Globals.app);

        Project first = project("first", "old");
        Project second = project("second", "old");
        set(subapp, "projects", List.of(first, second));
        ObjectNode old = status(List.of(first, second), 10);
        set(subapp, "engines", ElogWebClient.engines(old));
        properties(first, second);
        contexts(first, second);
        replies(first.withEngine("new"), second);
        check(!shell.isVisible(), "all SWT checks ran with the test shell hidden");
    }

    private Project project(String id, String engine) {
        return new Project(id, id, List.of(temporary.resolve("source")), temporary.resolve("syslib"), engine);
    }

    private ObjectNode status(List<Project> projects, long pid) {
        ObjectNode status = JSON.createObjectNode();
        status.put("pid", pid).put("defaultEngine", "old").put("latestEngine", "new").put("defaultSyslib", "");
        var engines = status.putArray("engines");
        for (String version : List.of("old", "new")) {
            engines.addObject().put("version", version).put("default", version.equals("old"))
                    .put("latest", version.equals("new")).put("grammarRevision", 1).put("indexRevision", 1)
                    .put("grammarLoaded", true).put("grammarStatus", "Grammar loaded");
        }
        var registered = status.putArray("projects");
        for (Project project : projects) {
            var node = registered.addObject();
            node.put("id", project.id()).put("name", project.name()).put("engine", project.engine())
                    .put("effectiveSyslib", project.syslib().toString()).put("status", "1 file indexed").put("files", 1);
            for (Path root : project.roots()) node.withArray("roots").add(root.toString());
        }
        return status;
    }

    private ElogProjectFrame propertiesFrame(Project project) throws Exception {
        ElogProjectFrame frame = new ElogProjectFrame(subapp, project.id());
        set(frame, "tabs", new CTabFolder(frame, SWT.NONE));
        call(frame, "createPropertiesTab", new Class<?>[0]);
        SectionedBar3 bar = (SectionedBar3) get(frame, "propertiesBar");
        fonts.add(bar.getBarFont());
        @SuppressWarnings("unchecked")
        Map<String, ElogProjectFrame> frames = (Map<String, ElogProjectFrame>) get(subapp, "projectFrames");
        frames.put(project.id(), frame);
        return frame;
    }

    private void properties(Project first, Project second) throws Exception {
        ElogProjectFrame firstFrame = propertiesFrame(first);
        ElogProjectFrame secondFrame = propertiesFrame(second);
        Project edited = first.withEngine("new");
        call(subapp, "saveProjects", new Class<?>[]{List.class}, List.of(edited, second));
        Path file = temporary.resolve("ElogProjects.json");
        log.trace("Reading saved fixture {}", file);
        check(ElogProjectRegistry.read(file).equals(List.of(edited, second)), "properties persist the selected engine");
        Object form = get(firstFrame, "form");
        check(call(form, "build", new Class<?>[0]).equals(edited), "the properties form refreshes to the saved registration");
        check(!(Boolean) call(form, "isModified", new Class<?>[0]), "Apply clears the form's modified state");
        call(subapp, "saveProjects", new Class<?>[]{List.class}, List.of(second));
        check(firstFrame.isDisposed() && !secondFrame.isDisposed(), "removing a project closes its frame while other project frames refresh");
        check(call(get(secondFrame, "form"), "build", new Class<?>[0]).equals(second), "the remaining properties form stays valid");
    }

    private void contexts(Project first, Project second) {
        ObjectNode initial = status(List.of(first, second), 10);
        var original = ElogWebClient.analysisContext(initial);
        ObjectNode progress = initial.deepCopy();
        ((ObjectNode) progress.path("projects").get(0)).put("files", 99).put("status", "Indexing");
        ((ObjectNode) progress.path("engines").get(0)).put("indexRevision", 2);
        check(original.equals(ElogWebClient.analysisContext(progress)), "index progress does not change analysis context");
        check(!original.equals(ElogWebClient.analysisContext(status(List.of(first.withEngine("new"), second), 10))),
                "switching a project's resolved engine changes analysis context");
        check(!original.equals(ElogWebClient.analysisContext(status(List.of(first, second), 11))),
                "a restarted service changes context even with the same grammar revisions");
        ObjectNode library = initial.deepCopy();
        ((ObjectNode) library.path("projects").get(0)).put("effectiveSyslib", temporary.toString());
        check(!original.equals(ElogWebClient.analysisContext(library)), "a changed effective syslib changes analysis context");
    }

    private void replies(Project first, Project second) throws Exception {
        workers = Executors.newVirtualThreadPerTaskExecutor();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(workers);
        server.createContext("/api/analyze", this::analyze);
        server.start();
        log.trace("Fake analysis service bound to {}", server.getAddress());
        set(subapp, "serverUrl", "http://127.0.0.1:" + server.getAddress().getPort());
        set(subapp, "active", true);
        set(subapp, "analysisDelayMs", 0);
        set(subapp, "projects", List.of(first, second));
        ElogEditorFrame editor = new ElogEditorFrame(subapp, null, ElogFile.empty());
        call(subapp, "statusReceived", new Class<?>[]{com.fasterxml.jackson.databind.JsonNode.class},
                status(List.of(first.withEngine("old"), second), 10));
        pumpUntil(() -> requests.get() == 1);
        call(subapp, "statusReceived", new Class<?>[]{com.fasterxml.jackson.databind.JsonNode.class},
                status(List.of(first, second), 10));
        pumpUntil(() -> getUnchecked(editor, "analysis") != null);
        Analysis fresh = (Analysis) get(editor, "analysis");
        check(fresh.issues().isEmpty(), "engine switch re-analyzes an unchanged open document");
        releaseOld.countDown();
        pumpUntil(() -> replies.get() >= 2);
        pumpFor(200);
        check(get(editor, "analysis") == fresh, "a delayed reply from the old engine cannot replace the fresh analysis");

        int beforeProgress = requests.get();
        ObjectNode progress = status(List.of(first, second), 10);
        ((ObjectNode) progress.path("engines").get(0)).put("indexRevision", 9);
        call(subapp, "statusReceived", new Class<?>[]{com.fasterxml.jackson.databind.JsonNode.class}, progress);
        pumpFor(100);
        check(requests.get() == beforeProgress, "routine index changes do not create an analysis loop");

        call(subapp, "statusReceived", new Class<?>[]{com.fasterxml.jackson.databind.JsonNode.class},
                status(List.of(first, second), 11));
        pumpUntil(() -> requests.get() > beforeProgress);
        check(requests.get() > beforeProgress, "service restart refreshes analysis with unchanged grammar revisions");
        set(subapp, "active", false);
    }

    private void analyze(HttpExchange exchange) throws java.io.IOException {
        int request = requests.incrementAndGet();
        log.trace("Fake service received analysis request {}", request);
        exchange.getRequestBody().readAllBytes();
        if (request == 1) {
            try {
                if (!releaseOld.await(5, TimeUnit.SECONDS)) throw new java.io.IOException("Old reply was not released");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new java.io.IOException(ex);
            }
        }
        ObjectNode response = JSON.createObjectNode();
        response.put("success", true);
        ObjectNode data = response.putObject("data");
        data.putArray("spans");
        data.putArray("ranges");
        data.putObject("pairs");
        data.putArray("findings");
        var issues = data.putArray("issues");
        if (request == 1) issues.addObject().put("start", 0).put("end", 1).put("message", "obsolete engine error");
        byte[] bytes = response.toString().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
        replies.incrementAndGet();
        log.trace("Fake service returned analysis request {}", request);
    }

    private void pumpUntil(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            if (!display.readAndDispatch()) Thread.sleep(2);
        }
        if (!condition.getAsBoolean()) throw new AssertionError("Timed out waiting for editor response");
    }

    private void pumpFor(long millis) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        while (System.nanoTime() < deadline) if (!display.readAndDispatch()) Thread.sleep(2);
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        return switch (method.getName()) {
            case "getDisplay" -> display;
            case "getShell" -> shell;
            case "getStaging" -> staging;
            case "getWorkingDirectory", "getConfigDirectory" -> temporary;
            case "getDefaultMonospacedFontDataCfg", "getDefaultEditorFontDataCfg", "getAppFontDataCfg" -> font;
            case "getIconCache" -> icons;
            case "getDpiScaleX", "getDpiScaleY" -> 1.0;
            case "getLocation" -> PanelName.STAGING;
            case "getAppName" -> "ElogEditorRefreshChecks";
            case "findSubapps", "getAllFrames" -> List.of();
            case "createFont" -> new Font(display, font.toFontData());
            case "removeFrame" -> { staging.removeFrame((ContentFrame) args[0]); yield null; }
            case "toString" -> "Hidden editor test application";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> throw new UnsupportedOperationException("Unexpected App call: " + method.getName());
        };
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    private static Object get(Object target, String name) throws Exception { return field(target, name).get(target); }
    private static Object getUnchecked(Object target, String name) {
        try { return get(target, name); } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    private static void set(Object target, String name, Object value) throws Exception { field(target, name).set(target, value); }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof Exception exception) throw exception;
            if (ex.getCause() instanceof Error error) throw error;
            throw ex;
        }
    }

    private void check(boolean condition, String message) {
        report.add((condition ? "PASS " : "FAIL ") + message);
        if (condition) log.info("PASS {}", message);
        else { failures++; log.error("FAIL {}", message); }
    }

    private void finish() throws Exception {
        releaseOld.countDown();
        if (server != null) server.stop(0);
        if (workers != null) workers.close();
        if (shell != null && !shell.isDisposed()) shell.dispose();
        for (Font font : fonts) if (!font.isDisposed()) font.dispose();
        if (icons != null) icons.disposeAll();
        if (display != null && !display.isDisposed()) display.dispose();
        Globals.app = null;
        if (temporary != null) {
            log.trace("Deleting isolated fixture {}", temporary);
            try (var files = Files.walk(temporary)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        Path directory = WORKING.resolve("test_reports");
        Files.createDirectories(directory);
        Path file = directory.resolve("elog_editor_refresh_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt");
        log.trace("Writing report {}", file);
        Files.write(file, report);
        log.info("Report written: {} ({} failures)", file, failures);
    }
}
