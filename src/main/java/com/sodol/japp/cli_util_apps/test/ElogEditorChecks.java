package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.japp.elog.ElogFile;
import com.sodol.japp.elog.ElogGrammar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Headless checks. Creates only temporary fixtures and a dated test report. */
public class ElogEditorChecks {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final Path SYSLIB = Path.of("C:\\Users\\dsodo\\project\\2026\\elog\\elog_design\\elog_dropbox\\omega\\syslib");
    private final List<String> report = new ArrayList<>();
    private int passed;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, ElogEditorChecks.class, Level.INFO);
        log.info("Startup complete; PID={}", ProcessHandle.current().pid());
        ElogEditorChecks checks = new ElogEditorChecks();
        try {
            checks.grammarChecks();
            checks.fileChecks();
            checks.pathChecks();
            checks.report.add("PASS: " + checks.passed + " checks");
            log.info("PASS: {} checks", checks.passed);
        } catch (Exception | AssertionError ex) {
            checks.report.add("FAIL: " + ex);
            log.error("ElogEditor checks failed", ex);
            throw ex;
        } finally {
            Path reports = WORKING_DIR.resolve("test_reports");
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
            Path report = reports.resolve(stamp + "_elog_editor.txt");
            log.trace("Creating report directory {}", reports);
            Files.createDirectories(reports);
            log.trace("Writing test report {}", report);
            Files.writeString(report, String.join("\n", checks.report) + "\n");
            log.info("Report: {}", report);
        }
    }

    private void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        passed++;
        report.add("PASS " + description);
        log.info("PASS {}", description);
    }

    private void grammarChecks() throws Exception {
        ElogGrammar.Sources sources = ElogGrammar.Sources.read(WORKING_DIR.resolve("data/elog/ElogLexer.g4"),
                WORKING_DIR.resolve("data/elog/ElogParser.g4"));
        ElogGrammar grammar = ElogGrammar.load(sources);
        String source = "$Predicate Человек;\r\n_x, Человек(_x) -> ¬A(_x);\r\n"
                + "/* multi\r\nline */\r\n_T ≡ X; X = \"😀\"; .. { [x, y]; };";
        ElogGrammar.Analysis analysis = grammar.analyze(source);
        check(analysis.issues().isEmpty(), "Cyrillic names, generated names, rules and nested scopes parse");
        for (ElogGrammar.Span token : analysis.tokens()) {
            check(token.start() >= 0 && token.end() <= source.length() && token.end() >= token.start(),
                    "Valid UTF-16 range for " + token.name() + " at " + token.start());
        }
        String unicode = "\"😀\"; $Predicate Тест;";
        analysis = grammar.analyze(unicode);
        ElogGrammar.Span name = token(analysis, "PREDICATE_NAME", 0);
        check(name.start() == unicode.indexOf("Тест")
                && unicode.substring(name.start(), name.end()).equals("Тест"), "Offsets after a supplementary Unicode character");
        ElogGrammar.Span quoted = token(analysis, "STRING_DOUBLE", 0);
        check(quoted.length() == 4, "Supplementary Unicode string has correct UTF-16 length");

        analysis = grammar.analyze("a<->b; a<=b; a:=b; a<>b; .. {};");
        check(token(analysis, "OP_BIDIRECTION", 0).length() == 3, "Longest operator <->");
        check(token(analysis, "OP_LE", 0).length() == 2, "Longest operator <=");
        check(token(analysis, "OP_ASSIGN", 0).length() == 2, "Longest operator :=");
        check(token(analysis, "OP_NE", 0).length() == 2, "Longest operator <>");
        check(analysis.issues().isEmpty(), "Operator expressions parse");

        String incomplete = "x;\n/* unfinished\nТест;";
        analysis = grammar.analyze(incomplete);
        check(token(analysis, "COMMENT_BLOCK", 0).end() == incomplete.length(), "Unclosed comment stays colored through EOF");
        check(!analysis.issues().isEmpty(), "Unclosed comment is reported");
        analysis = grammar.analyze("x = \"unfinished\n$Predicate P;");
        check(token(analysis, "KEYWORD_DECL", 0).start() == 16, "Highlighting resumes after an unfinished single-line string");
        check(!grammar.analyze("(x];").issues().isEmpty(), "Mismatched brackets are reported");

        String changedLexer = sources.lexer().replace("OP_EQUAL : '=';", "OP_EQUAL : '=' | '==';");
        check(!changedLexer.equals(sources.lexer()), "Runtime grammar fixture changes an operator");
        ElogGrammar changed = ElogGrammar.load(new ElogGrammar.Sources(sources.lexerFile(), sources.parserFile(), changedLexer, sources.parser()));
        check(token(changed.analyze("x==y;"), "OP_EQUAL", 0).length() == 2, "Changed grammar works without Java generation");
        check(token(grammar.analyze("x==y;"), "OP_EQUAL", 0).length() == 1, "Previous grammar remains independent");

        boolean rejected = false;
        try {
            ElogGrammar.load(new ElogGrammar.Sources(sources.lexerFile(), sources.parserFile(), sources.lexer(),
                    "parser grammar ElogParser; document : ("));
        } catch (IOException ex) { rejected = true; }
        check(rejected, "Invalid grammar is rejected");
        check(grammar.analyze("x;").issues().isEmpty(), "Previous grammar still works after invalid replacement");

        rejected = false;
        try {
            String withAction = sources.lexer().replace("lexer grammar ElogLexer;",
                    "lexer grammar ElogLexer;\n@members { int unsupportedAction; }");
            ElogGrammar.load(new ElogGrammar.Sources(sources.lexerFile(), sources.parserFile(), withAction, sources.parser()));
        } catch (IOException ex) { rejected = true; }
        check(rejected, "Embedded Java actions are rejected");

        log.trace("Listing Elog system library {}", SYSLIB);
        try (Stream<Path> files = Files.list(SYSLIB)) {
            for (Path file : files.filter(ElogEditorChecks::isElog).sorted().toList()) {
                log.trace("Reading corpus file {}", file);
                ElogGrammar.Analysis corpus = grammar.analyze(Files.readString(file));
                check(corpus.issues().isEmpty(), "Current syslib parses: " + file.getFileName() + " " + corpus.issues());
            }
        }
    }

    private static boolean isElog(Path path) { return path.toString().endsWith(".elog"); }

    private static ElogGrammar.Span token(ElogGrammar.Analysis analysis, String name, int occurrence) {
        for (ElogGrammar.Span token : analysis.tokens()) {
            if (token.name().equals(name) && occurrence-- == 0) return token;
        }
        throw new AssertionError("Missing token " + name + " in " + analysis.source());
    }

    private void pathChecks() throws Exception {
        Path opened = SYSLIB.resolve("radix_int.elog").toAbsolutePath().normalize();
        log.trace("Resolving existing linked-path fixture {}", opened);
        check(!opened.toRealPath().equals(opened), "Fixture reaches radix_int.elog through the elog_dropbox link");
        Path document = ElogFile.canonicalPath(opened);
        check(document.equals(opened), "Editor retains the opened project path through elog_dropbox");
        Path project = WORKING_DIR.resolveSibling("elog");
        log.trace("Creating sandbox for Elog project {}", project);
        SandboxRegistryRealPaths sandbox = new SandboxRegistryRealPaths(project.toString(),
                new String[] {project.toString()});
        check(sandbox.resolve(document.toString()).equals(document),
                "Editor path remains accessible to guided reading within the project sandbox");
        check(ElogFile.canonicalPath(sandbox.resolve(opened.toString())).equals(document),
                "Guided-reading path lookup retains the open document identity");
    }

    private void fileChecks() throws Exception {
        log.trace("Creating temporary Elog file fixtures");
        Path directory = Files.createTempDirectory("elog-editor-check-");
        try {
            roundTrip(directory.resolve("lf.elog"), "Тест;\nx;\n".getBytes(StandardCharsets.UTF_8));
            roundTrip(directory.resolve("mixed.elog"), "Тест;\r\nx;\ny;\r".getBytes(StandardCharsets.UTF_8));
            byte[] utf8 = "Тест;\r\n".getBytes(StandardCharsets.UTF_8);
            byte[] withBom = new byte[utf8.length + 3];
            withBom[0] = (byte) 0xEF; withBom[1] = (byte) 0xBB; withBom[2] = (byte) 0xBF;
            System.arraycopy(utf8, 0, withBom, 3, utf8.length);
            roundTrip(directory.resolve("bom.elog"), withBom);
            byte[] utf16 = "Тест;\r\n".getBytes(StandardCharsets.UTF_16LE);
            withBom = new byte[utf16.length + 2];
            withBom[0] = (byte) 0xFF; withBom[1] = (byte) 0xFE;
            System.arraycopy(utf16, 0, withBom, 2, utf16.length);
            roundTrip(directory.resolve("utf16.elog"), withBom);

            Path path = directory.resolve("external.elog");
            ElogFile.Contents saved = ElogFile.write(path, "x;", ElogFile.empty());
            check(ElogFile.unchanged(path, saved), "Saved file matches its baseline");
            log.trace("Changing fixture externally {}", path);
            Files.writeString(path, "y;");
            check(!ElogFile.unchanged(path, saved), "External modification is detected");
            log.trace("Deleting external-change fixture {}", path);
            Files.delete(path);
            check(!ElogFile.unchanged(path, saved), "External deletion is detected");

            Path occupied = directory.resolve("occupied.elog");
            log.trace("Creating occupied destination fixture {}", occupied);
            Files.createDirectory(occupied);
            Files.writeString(occupied.resolve("preserve.txt"), "keep");
            boolean failed = false;
            try { ElogFile.write(occupied, "replacement", ElogFile.empty()); }
            catch (IOException ex) { failed = true; }
            check(failed, "Unwritable destination reports failure");
            log.trace("Reading occupied destination sentinel {}", occupied);
            check(Files.readString(occupied.resolve("preserve.txt")).equals("keep"), "Failed save preserves existing destination");
        } finally {
            log.trace("Removing temporary Elog fixtures {}", directory);
            try (Stream<Path> files = Files.walk(directory)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private void roundTrip(Path path, byte[] bytes) throws IOException {
        log.trace("Writing encoding fixture {}", path);
        Files.write(path, bytes);
        ElogFile.Contents loaded = ElogFile.read(path);
        ElogFile.write(path, loaded.text(), loaded);
        log.trace("Reading saved encoding fixture {}", path);
        check(Arrays.equals(bytes, Files.readAllBytes(path)), "Byte-preserving save: " + path.getFileName());
    }
}
