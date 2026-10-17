package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileReadTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Read file contents as exact bytes, with optional line offset/max_lines.
 *
 * By default the output is the raw file content (CRLF and trailing newline preserved),
 * so it can be used verbatim as the old_string for the {@code edit} tool. Set
 * line_numbers to prefix each line with its 1-based number for navigation; numbered
 * output is NOT byte-exact and must not be used to build an edit old_string.
 *
 * The file is streamed in fixed-size chunks: lines before the offset are scanned and
 * discarded without buffering, and max_bytes caps the returned window counted from the
 * offset — so reads deep into very large files are memory-safe.
 */
public class ReadFileTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_MAX_BYTES = 1024 * 1024; // 1 MB
    private static final int CHUNK_SIZE = 64 * 1024;

    @Override
    public String getToolName() { return "read_file"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File path to read");

        ObjectNode offsetProp = props.putObject("offset");
        offsetProp.put("type", "integer");
        offsetProp.put("description", "Line offset (0-based)");

        ObjectNode maxLinesProp = props.putObject("max_lines");
        maxLinesProp.put("type", "integer");
        maxLinesProp.put("description", "Max number of LINES to read (not bytes - use max_bytes for a byte cap).");

        ObjectNode maxBytesProp = props.putObject("max_bytes");
        maxBytesProp.put("type", "integer");
        maxBytesProp.put("description", "Max bytes to return, counted from the line offset "
            + "(default 1048576). The skipped prefix is streamed, not buffered, so deep "
            + "offsets in very large files are safe. Output is truncated if the window "
            + "exceeds this.");

        ObjectNode lineNumbersProp = props.putObject("line_numbers");
        lineNumbersProp.put("type", "boolean");
        lineNumbersProp.put("description", "Prefix each line with its 1-based number "
            + "(for navigation only; numbered output is NOT byte-exact and must not be "
            + "used as an edit old_string). Default false.");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("read_file",
            "Read file contents as exact bytes (CRLF preserved). offset and max_lines page "
                + "by LINE (max_lines counts lines, not bytes). max_bytes caps the returned "
                + "bytes (default 1048576). line_numbers for navigation. "
                + "NOTE TO ASSISTANT: if the harness reports this result was too large and "
                + "truncated it (e.g. 'Output too large ... saved to tool-results ... preview "
                + "only'), STOP - do not act on the partial content. Tell the user the output "
                + "was clipped by Claude Code's MCP output cap (MAX_MCP_OUTPUT_TOKENS in "
                + "~/.claude/settings.json env, default 25000) and that raising it and "
                + "restarting is needed to receive the full read.",
            inputSchema, 500_000, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistry registry;

    public ReadFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("File path to read")
    private String path;

    @JsonProperty
    @JsonPropertyDescription("Line offset (0-based)")
    private Integer offset;

    @JsonProperty("max_lines")
    @JsonPropertyDescription("Max number of lines to read (not bytes)")
    private Integer max_lines;

    @JsonProperty("max_bytes")
    @JsonPropertyDescription("Max bytes to return, counted from the line offset (default 1048576)")
    private Integer max_bytes;

    @JsonProperty("line_numbers")
    @JsonPropertyDescription("Prefix each line with its 1-based number (navigation only)")
    private Boolean line_numbers;

    @Override
    public ToolResult run() {
        boolean numbered = line_numbers != null && line_numbers;
        log.trace("read_file: path={}, offset={}, max_lines={}, max_bytes={}, line_numbers={}", path, offset, max_lines, max_bytes, numbered);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            String binary = binaryDescription(realPath);
            if (binary != null) {
                log.trace("read_file: binary file refused: {}", realPath);
                return ToolResult.error(binary);
            }

            int cap = (max_bytes != null && max_bytes > 0) ? max_bytes : DEFAULT_MAX_BYTES;
            int off = (offset != null && offset > 0) ? offset : 0;
            long lim = max_lines != null ? Math.max(max_lines, 0) : Long.MAX_VALUE;

            Window window = readWindow(realPath, off, lim, cap);

            String content = new String(window.bytes(), StandardCharsets.UTF_8);

            if (numbered) {
                // Split keeping each line's terminator attached, so CRLF survives.
                // A trailing empty element (window ended with a newline) is dropped
                // to avoid a phantom numbered line.
                String[] parts = content.split("(?<=\n)", -1);
                int total = parts.length;
                if (total > 0 && parts[total - 1].isEmpty()) {
                    total--;
                }
                StringBuilder sb = new StringBuilder(content.length() + total * 8);
                for (int i = 0; i < total; i++) {
                    sb.append(off + i + 1).append('\t').append(parts[i]);
                }
                content = sb.toString();
            }

            log.trace("read_file: offset={}, returned {} bytes, truncated={}", off, window.bytes().length, window.truncated());

            if (window.truncated()) {
                content = content + "\n\n[read_file: output truncated to " + cap
                    + " bytes from the offset; more content follows. Pass a bigger max_bytes to read more.]";
            }

            notifyExecuted();
            return ToolResult.success(content);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("read_file error: {}", e.getMessage(), e);
            return ToolResult.error("Read error: " + e.getMessage());
        }
    }

    /**
     * A refusal for a file whose first bytes hold a NUL, or null for text. Decoding such a file as
     * UTF-8 would hand the model garbage, and the NULs break JSON stores downstream. The kind is
     * read from the magic bytes so an image is named as one; UTF-16 text is refused as well,
     * since this tool decodes UTF-8 only.
     */
    private static String binaryDescription(Path file) throws IOException {
        byte[] head = new byte[8192];
        int length;
        try (InputStream in = Files.newInputStream(file)) {
            length = in.readNBytes(head, 0, head.length);
        }
        boolean nul = false;
        for (int i = 0; i < length; i++) if (head[i] == 0) { nul = true; break; }
        if (!nul) return null;
        String kind = magicKind(head, length);
        long size = Files.size(file);
        String shown = size < 1024 ? size + " bytes" : size < 1024 * 1024 ? (size + 512) / 1024 + " KB" : String.format("%.1f MB", size / (1024.0 * 1024));
        String advice = kind.startsWith("image/")
            ? "Images are viewed with Claude's native Read tool when the session allows it; read_file returns text only."
            : "read_file returns UTF-8 text only; this file has no text to read (or is UTF-16, which this tool does not decode).";
        return "Binary file (" + kind + ", " + shown + "): " + file.getFileName() + ". " + advice;
    }

    private static String magicKind(byte[] b, int n) {
        if (n >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (n >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (n >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "image/gif";
        if (n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (n >= 2 && b[0] == 'B' && b[1] == 'M') return "image/bmp";
        if (n >= 4 && b[0] == 0 && b[1] == 0 && b[2] == 1 && b[3] == 0) return "image/x-icon";
        if (n >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if (n >= 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4) return "application/zip";
        if (n >= 4 && (b[0] & 0xFF) == 0xCA && (b[1] & 0xFF) == 0xFE && (b[2] & 0xFF) == 0xBA && (b[3] & 0xFF) == 0xBE) return "application/java-vm";
        if (n >= 2 && b[0] == 'M' && b[1] == 'Z') return "application/vnd.microsoft.portable-executable";
        if (n >= 2 && ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE || (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)) return "text/utf-16";
        return "application/octet-stream";
    }

    /** Collected window bytes plus whether the byte cap cut the window short. */
    private record Window(byte[] bytes, boolean truncated) {}

    /**
     * Stream the file in CHUNK_SIZE chunks: skip skipLines lines without buffering them,
     * then collect up to limitLines lines, holding at most capBytes (+1 to detect the cut).
     */
    private static Window readWindow(Path file, long skipLines, long limitLines, int capBytes) throws IOException {
        if (limitLines <= 0) {
            return new Window(new byte[0], false);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(capBytes + 1, CHUNK_SIZE));
        byte[] chunk = new byte[CHUNK_SIZE];
        long linesToSkip = skipLines;
        long linesLeft = limitLines;
        boolean done = false;

        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while (!done && (n = in.read(chunk)) != -1) {
                int pos = 0;

                // Skip phase: discard bytes until the offset line is reached. Nothing is buffered.
                while (linesToSkip > 0 && pos < n) {
                    if (chunk[pos++] == '\n') {
                        linesToSkip--;
                    }
                }

                // Collect phase: consume until the limit-th newline or one byte past the cap.
                int runStart = pos;
                while (pos < n) {
                    if (out.size() + (pos - runStart) > capBytes) {
                        done = true;
                        break;
                    }
                    byte b = chunk[pos++];
                    if (b == '\n' && --linesLeft == 0) {
                        done = true;
                        break;
                    }
                }
                out.write(chunk, runStart, pos - runStart);
            }
        }

        byte[] bytes = out.toByteArray();
        boolean truncated = bytes.length > capBytes;
        if (truncated) {
            bytes = Arrays.copyOf(bytes, trimToUtf8Boundary(bytes, capBytes));
        }
        return new Window(bytes, truncated);
    }

    /**
     * Largest cut at or below the requested one that does not split a multi-byte
     * UTF-8 sequence ('\n' scanning is unaffected: 0x0A never occurs inside one).
     */
    private static int trimToUtf8Boundary(byte[] bytes, int cut) {
        int i = cut;
        while (i > 0 && (bytes[i - 1] & 0xC0) == 0x80) {
            i--; // continuation bytes
        }
        if (i == 0) {
            return cut; // malformed input; keep the requested cut
        }
        int lead = bytes[i - 1] & 0xFF;
        if (lead < 0x80) {
            return cut; // ASCII — the cut is on a boundary
        }
        int seqLen = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : 2;
        return (i - 1) + seqLen <= cut ? cut : i - 1; // complete sequence → keep; partial → drop it
    }
}
