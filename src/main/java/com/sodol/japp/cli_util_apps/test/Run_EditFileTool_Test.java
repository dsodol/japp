package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.file_tools.EditFileTool;
import com.sodol.dscw.mcp.tools.file_tools.ReadFileTool;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxRegistryAllAllowed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Test utility for EditFileTool (edit) and the raw-byte / line_numbers ReadFileTool.
 *
 * Mirrors the server's execution path: a fresh tool instance is populated from a
 * JSON args node via readerForUpdating (exactly like ToolEntry.execute), then run().
 * All I/O is logged on TRACE.
 */
public class Run_EditFileTool_Test {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SandboxRegistry REGISTRY = new SandboxRegistryAllAllowed();

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, Run_EditFileTool_Test.class, Level.INFO);
        log.info("PID: {}", ProcessHandle.current().pid());

        Path dir = WORKING_DIR.resolve("data_runtime").resolve("test_edit_file_tool");
        Files.createDirectories(dir);
        log.trace("test dir: {}", dir);

        testEditSingleLf(dir);
        testEditSingleCrlf(dir);
        testEditNotFound(dir);
        testEditNonUnique(dir);
        testEditReplaceAll(dir);
        testEditNoop(dir);
        testEditDelete(dir);
        testReadRawCrlf(dir);
        testReadLineNumbers(dir);
        testReadOffsetLimitPreservesCrlf(dir);

        log.info("=== RESULTS === passed={}, failed={}", passed, failed);
        if (failed > 0) {
            log.error("TEST FAILURES: {}", failed);
            System.exit(1);
        }
        log.info("ALL TESTS PASSED");
    }

    // ── edit cases ───────────────────────────────────────────────────────────

    private static void testEditSingleLf(Path dir) throws Exception {
        Path f = write(dir, "single_lf.txt", "alpha\nbeta\ngamma\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", "beta", "new_string", "BETA"));
        check("edit single LF: success", r.success());
        check("edit single LF: content", Files.readString(f).equals("alpha\nBETA\ngamma\n"));
    }

    private static void testEditSingleCrlf(Path dir) throws Exception {
        Path f = write(dir, "single_crlf.txt", "alpha\r\nbeta\r\ngamma\r\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", "beta", "new_string", "BETA"));
        check("edit single CRLF: success", r.success());
        String after = Files.readString(f);
        check("edit single CRLF: content", after.equals("alpha\r\nBETA\r\ngamma\r\n"));
        // Edited line must retain CRLF on both sides (not be flattened to a bare \n).
        check("edit single CRLF: CRLF preserved", after.contains("\r\nBETA\r\n"));
    }

    private static void testEditNotFound(Path dir) throws Exception {
        Path f = write(dir, "notfound.txt", "hello world\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", "absent", "new_string", "x"));
        check("edit not found: error", !r.success());
        check("edit not found: unchanged", Files.readString(f).equals("hello world\n"));
    }

    private static void testEditNonUnique(Path dir) throws Exception {
        Path f = write(dir, "nonunique.txt", "x\nx\nx\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", "x", "new_string", "y"));
        check("edit non-unique: error", !r.success());
        check("edit non-unique: unchanged", Files.readString(f).equals("x\nx\nx\n"));
    }

    private static void testEditReplaceAll(Path dir) throws Exception {
        Path f = write(dir, "replaceall.txt", "x\nx\nx\n");
        ObjectNode n = node("path", f.toString(), "old_string", "x", "new_string", "y");
        n.put("replace_all", true);
        ToolResult r = edit(n);
        check("edit replace_all: success", r.success());
        check("edit replace_all: content", Files.readString(f).equals("y\ny\ny\n"));
        check("edit replace_all: count message", r.text().contains("3 replacements"));
    }

    private static void testEditNoop(Path dir) throws Exception {
        Path f = write(dir, "noop.txt", "same\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", "same", "new_string", "same"));
        check("edit no-op (old==new): error", !r.success());
    }

    private static void testEditDelete(Path dir) throws Exception {
        Path f = write(dir, "delete.txt", "keep REMOVE keep\n");
        ToolResult r = edit(node("path", f.toString(), "old_string", " REMOVE", "new_string", ""));
        check("edit delete: success", r.success());
        check("edit delete: content", Files.readString(f).equals("keep keep\n"));
    }

    // ── read cases ───────────────────────────────────────────────────────────

    private static void testReadRawCrlf(Path dir) throws Exception {
        String original = "one\r\ntwo\r\nthree\r\n";
        Path f = write(dir, "read_crlf.txt", original);
        ToolResult r = read(node("path", f.toString()));
        check("read raw CRLF: success", r.success());
        check("read raw CRLF: bytes identical to disk", r.text().equals(original));
    }

    private static void testReadLineNumbers(Path dir) throws Exception {
        Path f = write(dir, "read_numbered.txt", "aaa\nbbb\nccc\n");
        ObjectNode n = node("path", f.toString());
        n.put("line_numbers", true);
        ToolResult r = read(n);
        check("read numbered: success", r.success());
        check("read numbered: format", r.text().equals("1\taaa\n2\tbbb\n3\tccc\n"));
    }

    private static void testReadOffsetLimitPreservesCrlf(Path dir) throws Exception {
        Path f = write(dir, "read_slice.txt", "L0\r\nL1\r\nL2\r\nL3\r\n");
        ObjectNode n = node("path", f.toString());
        n.put("offset", 1);
        n.put("limit", 2);
        ToolResult r = read(n);
        check("read slice: success", r.success());
        check("read slice: lines 1-2 with CRLF", r.text().equals("L1\r\nL2\r\n"));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static ToolResult edit(ObjectNode args) throws Exception {
        EditFileTool tool = new EditFileTool(REGISTRY, null);
        return execute(tool, args);
    }

    private static ToolResult read(ObjectNode args) throws Exception {
        ReadFileTool tool = new ReadFileTool(REGISTRY, null);
        return execute(tool, args);
    }

    /** Replicate the server path: bind JSON args into the tool, then run. */
    private static ToolResult execute(McpTool tool, ObjectNode args) throws Exception {
        log.trace("execute {}: args={}", tool.getToolName(), args);
        JSON.readerForUpdating(tool).readValue((com.fasterxml.jackson.databind.JsonNode) args);
        ToolResult r = tool.run();
        log.trace("execute {}: success={}, text={}", tool.getToolName(), r.success(), r.text());
        return r;
    }

    private static Path write(Path dir, String name, String content) throws Exception {
        Path f = dir.resolve(name);
        Files.writeString(f, content);
        log.trace("wrote {} ({} bytes)", f, content.length());
        return f;
    }

    private static ObjectNode node(String... kv) {
        ObjectNode n = JSON.createObjectNode();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            n.put(kv[i], kv[i + 1]);
        }
        return n;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            log.info("PASS: {}", name);
        } else {
            failed++;
            log.error("FAIL: {}", name);
        }
    }
}
