package com.sodol.japp.elog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keyword shortcuts of the Elog editors: in the editor, Tab after {@code $} and an abbreviation
 * replaces both by the expansion, the caret landing at {@code |} or at the end. The table is the
 * text file {@link #FILE_NAME} in an application's configuration directory, one shortcut per line
 * (abbreviation, whitespace, expansion; {@code #} lines are comments), created with {@link #DEFAULTS}
 * when missing. Both the SWT editor and ElogIdeWeb read it and hand it to the page as the
 * {@code shortcuts} option, so the bridge script needs no knowledge of the file.
 */
public final class ElogShortcuts {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    public static final String FILE_NAME = "ElogShortcuts.txt";

    /** Trailing spaces in expansions are kept with the text block's \s escape. */
    public static final String DEFAULTS = """
            # Elog keyword shortcuts: in the editor type $ and the abbreviation, then Tab.
            # One per line: abbreviation, whitespace, expansion. | marks where the caret lands;
            # without it the caret goes to the end. Abbreviations are case-sensitive.
            # This file is re-read within two seconds of a change.
            P     $Predicate |;
            F     $Function |;
            M     $Macro |;
            E     $Enaming | = ;
            OE    $OrderedEnaming | = ;
            DP    $DefaultPackage |;
            ex    $exists\s
            sel   $select\s
            def   $default\s
            """;

    private ElogShortcuts() {}

    /** The table of {@code file}, created with the defaults when missing; empty, with a log line, when it cannot be read. */
    public static Map<String, String> load(Path file) {
        try {
            writeDefaultsIfMissing(file);
            return read(file);
        } catch (IOException ex) {
            log.warn("Cannot read Elog keyword shortcuts {}: {}", file, ex.getMessage());
            return Map.of();
        }
    }

    public static void writeDefaultsIfMissing(Path file) throws IOException {
        if (Files.exists(file)) return;
        Files.createDirectories(file.getParent());
        Files.writeString(file, DEFAULTS, StandardCharsets.UTF_8);
        log.info("Elog keyword shortcuts created with defaults: {}", file);
    }

    /** Abbreviation to expansion, in file order; a later line for the same abbreviation wins. */
    public static Map<String, String> read(Path file) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            String stripped = line.stripLeading();
            int end = 0;
            while (end < stripped.length() && !Character.isWhitespace(stripped.charAt(end))) end++;
            String abbreviation = stripped.substring(0, end);
            if (abbreviation.startsWith("$")) abbreviation = abbreviation.substring(1);
            String expansion = stripped.substring(end).stripLeading();
            if (abbreviation.isEmpty() || expansion.isEmpty()) continue;
            result.put(abbreviation, expansion);
        }
        return result;
    }

    /** The table as the page's {@code shortcuts} option. */
    public static ObjectNode toJson(Map<String, String> shortcuts) {
        ObjectNode node = JSON.createObjectNode();
        for (Map.Entry<String, String> entry : shortcuts.entrySet()) node.put(entry.getKey(), entry.getValue());
        return node;
    }

    /** Size and modification time, to notice a change between polls; 0 when the file is absent. */
    public static long stamp(Path file) {
        try {
            return Files.size(file) * 31 + Files.getLastModifiedTime(file).toMillis();
        } catch (IOException ex) {
            return 0;
        }
    }
}
