package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.infra.AppLogger;
import com.sodol.japp.elog.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/** Headless project-assistance checks. Uses japp grammar files and temporary, self-contained sources. */
public final class ElogAssistanceChecks {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:/Users/dsodo/project/2026/japp");
    private final List<String> report = new ArrayList<>();
    private ElogGrammar grammar;
    private Path temporary;
    private int failures;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, ElogAssistanceChecks.class, Level.INFO);
        log.info("Startup complete; PID={}", ProcessHandle.current().pid());
        ElogAssistanceChecks checks = new ElogAssistanceChecks();
        try {
            checks.run();
        } catch (Exception | AssertionError ex) {
            checks.failures++;
            checks.report.add("ERROR " + ex);
            log.error("Assistance checks failed", ex);
            throw ex;
        } finally {
            checks.finish();
        }
        if (checks.failures != 0) throw new AssertionError(checks.failures + " assistance checks failed");
    }

    private void run() throws Exception {
        log.trace("Creating temporary Elog assistance fixtures");
        temporary = Files.createTempDirectory("elog-assistance-checks-");
        Path lexer = temporary.resolve("grammar one/custom-lexer.g4");
        Path parser = temporary.resolve("grammar two/custom-parser.g4");
        copy(WORKING_DIR.resolve("data/elog/ElogLexer.g4"), lexer);
        copy(WORKING_DIR.resolve("data/elog/ElogParser.g4"), parser);
        ElogGrammar.Sources sources = ElogGrammar.Sources.read(lexer, parser);
        grammar = ElogGrammar.load(sources);
        check(grammar.analyze("$Predicate Fruit;").issues().isEmpty(),
                "Grammar files accept custom names in different directories");
        semanticChecks();
        projectChecks();
        multiDirectoryChecks();
    }

    private void semanticChecks() {
        ElogSymbols.Document definitions = document("definitions.elog",
                "$Predicate Fruit; fruit, Fruit(fruit) -> { size:Integer; basket:Basket; $Function fruit.weight():Integer; }; "
                + "$Predicate Integer; n, Integer(n) -> { value; }; "
                + "$Predicate Basket; b, Basket(b) -> { count:Integer; }; "
                + "$Predicate Small; x, Small(x) -> Fruit(x);");
        check(has(assist("complete", "item:Small; item.si§", definitions), "size"),
                "Member completion follows an explicit predicate relationship across files");
        check(has(assist("complete", "item:Fruit; item.we§", definitions), "weight"),
                "Function member completion");
        check(has(assist("complete", "item:Fruit; item.basket.co§", definitions), "count"),
                "Member completion follows a field's declared predicate");
        ElogAssistance.Result definition = assist("definition", "item:Fr§uit;", definitions);
        check(definition.items().size() == 1 && definition.items().getFirst().location().file().equals(definitions.path),
                "Go to definition resolves a declaration in another file");
        check(assist("definition", "item:Fruit§;", definitions).items().size() == 1,
                "Go to definition works with the caret immediately after the name");
        check(assist("hover", "item:Fr§uit;", definitions).items().getFirst().detail().contains("$Predicate Fruit"),
                "Hover includes the source declaration");
        ElogAssistance.Result shadowed = assist("complete", "x:Fruit; { x:Integer; x.§ };", definitions);
        check(has(shadowed, "value") && !has(shadowed, "size"), "Inner declarations shadow outer declarations");
        check(!has(assist("complete", "[ x.§; x:Fruit; ];", definitions), "size"),
                "Ordered scope does not expose later declarations");
        check(has(assist("complete", "{ x.§; x:Fruit; };", definitions), "size"),
                "Unordered scope exposes later declarations");
        check(!has(assist("complete", "x, Fruit(x) -> { x.size; }; x.§", definitions), "size"),
                "Rule placeholders stay inside their sentence");
        check(has(assist("complete", "x, Fruit(x) -> { x.§ };", definitions), "size"),
                "Rule placeholders are visible in the consequent");
        check(assist("complete", "// item.si§", definitions).items().isEmpty(), "No completion in line comments");
        check(assist("complete", "value = \"item.si§\";", definitions).items().isEmpty(), "No completion in strings");
        check(has(assist("complete", "$Pred§", definitions), "$Predicate"), "Keyword completion");
        ElogAssistance.Result dollar = assist("complete", "$§", definitions);
        check(has(dollar, "$Predicate") && dollar.from() == 0, "A lone dollar prefix is replaced without duplication");
        check(has(assist("complete", "x:Fruit; { x.si§", definitions), "size"),
                "Incomplete blocks retain assistance");
        check(has(assist("complete", ".. { x:Fruit; }; x.si§", definitions), "size"),
                "Envelope names remain visible in the containing namespace");
        ElogSymbols.Document peers = document("peers.elog",
                "$Predicate Peered; x, Peered(x) -> { radix:Integer; $peers radix; };");
        check(assist("complete", "x:Peered; x.ra§", peers).items().size() == 1,
                "$peers does not duplicate an existing field declaration");
        ElogSymbols.Document qualified = document("qualified.elog", "$DefaultPackage ◆.◆foods; $Predicate Apple;");
        check(has(assist("complete", "◆.◆foods.Ap§", qualified), "Apple"), "Qualified package completion");
        check(assist("definition", "x:◆.◆foods.Ap§ple;", qualified).items().size() == 1,
                "Qualified package navigation");
        check(assist("definition", "x:Ap§ple;", qualified).items().isEmpty(),
                "A different default package does not leak an unqualified name");
        ElogSymbols.Document colors = document("colors.elog", "$OrderedEnaming Color = [Red, Blue];");
        check(has(assist("complete", "Color.R§", colors), "Red"), "Enaming member completion");
        ElogSymbols.Document duplicate = document("duplicate.elog", "$Predicate Fruit;");
        check(assist("definition", "x:Fr§uit;", definitions, duplicate).items().size() == 2,
                "Ambiguous declarations remain separate navigation choices");
        String unicode = "\"😀\"; $Predicate Фрукт;";
        ElogSymbols.Document unicodeDocument = document("unicode.elog", unicode);
        ElogAssistance.Result unicodeResult = assist("definition", "x:Фр§укт;", unicodeDocument);
        check(unicodeResult.items().getFirst().location().start() == unicode.indexOf("Фрукт"),
                "Declaration locations preserve UTF-16 offsets after supplementary characters");
        ElogSymbols.Document conditional = document("conditional.elog",
                "$Predicate A; $Predicate B; x, A(x), x > 0 -> B(x); b, B(b) -> { conditionalField; };");
        check(!has(assist("complete", "x:A; x.co§", conditional), "conditionalField"),
                "A conditional rule does not become an unconditional member relationship");
        ElogSymbols.Document dependent = document("dependent.elog",
                "$Predicate List; list,List(list) -> { $Predicate list.Position; pos:list.Position -> { item:Fruit; }; }; "
                + "$Predicate Holder; h,Holder(h) -> { digits:List; };");
        check(has(assist("complete", "x:Holder; pos:x.digits.Position; pos.it§", dependent), "item"),
                "Dependent member predicates follow the receiver field's description");
        ElogSymbols.Document references = document("references.elog", "a:Fruit; b:Fruit;");
        ElogAssistance.Result usages = assist("usages", "x:Fr§uit;", definitions, references);
        check(usages.items().stream().filter(item -> item.location().file().equals(references.path)).count() == 2,
                "Find usages resolves references across files");
        ElogAssistance.Result localUsages = assist("usages", "x:Fruit; { x:Integer; x.value; }; x§.size;", definitions);
        String localSource = "x:Fruit; { x:Integer; x.value; }; x.size;";
        check(localUsages.items().size() == 1
                        && localUsages.items().getFirst().location().start() == localSource.lastIndexOf("x.size"),
                "Find usages respects local shadowing");
        ElogAssistance.Result middle = assist("complete", "x:Fr§uit;", definitions);
        check(middle.to() - middle.from() == 5, "Completion replaces the whole identifier when invoked in its middle");
        check(!has(assist("complete", "Fruit; x:Fruit; x.si§", definitions), "size"),
                "A predicate placeholder shadows a global predicate's member descriptions");
    }

    private void projectChecks() throws IOException {
        Path root = temporary.resolve("project");
        Path nested = root.resolve("nested");
        Path other = temporary.resolve("other");
        Path library = temporary.resolve("syslib");
        Path declaration = root.resolve("sub/fruit.elog");
        write(declaration, "$Predicate Fruit;");
        write(nested.resolve("nested.elog"), "$Predicate NestedOnly;");
        write(other.resolve("other.elog"), "$Predicate OtherOnly;");
        write(library.resolve("common.elog"), "$Predicate LibraryName;");
        ElogProjectIndex.Project parent = new ElogProjectIndex.Project("parent", "Parent", List.of(root), library);
        ElogProjectIndex.Project child = new ElogProjectIndex.Project("child", "Nested", List.of(nested), library);
        ElogProjectIndex.Project unrelated = new ElogProjectIndex.Project("other", "Other", List.of(other), library);
        List<ElogProjectIndex.Project> projects = List.of(parent, child, unrelated);
        ElogProjectIndex index = new ElogProjectIndex();
        ElogProjectIndex.Snapshot snapshot = index.scan(projects, Map.of(), grammar, false);
        check(snapshot.projectFor(root.resolve("sub/edit.elog"), "") == parent,
                "A file in a subdirectory selects its enclosing project");
        check(snapshot.projectFor(nested.resolve("deep/edit.elog"), "") == child,
                "The nearest registered project root wins");
        ElogSymbols.Document current = ElogProjectIndex.parse(root.resolve("editing.elog"), "Fr", grammar);
        List<ElogSymbols.Document> context = snapshot.context(current, "");
        check(context.stream().anyMatch(document -> document.path.equals(declaration)), "Project context includes closed source files");
        check(context.stream().anyMatch(document -> document.path.equals(library.resolve("common.elog"))),
                "Project context includes configured syslib files");
        check(context.stream().noneMatch(document -> document.path.startsWith(nested) || document.path.startsWith(other)),
                "Nested and unrelated project files stay out of the parent context");

        snapshot = index.snapshot(projects, Map.of(declaration, "$Predicate Fresh;"), grammar);
        check(snapshot.documents().get(declaration).symbols.getFirst().name.equals("Fresh"),
                "Unsaved text overrides the disk index");
        snapshot = index.snapshot(projects, Map.of(), grammar);
        check(snapshot.documents().get(declaration).symbols.getFirst().name.equals("Fruit"),
                "Closing an unsaved buffer restores the disk source");
        write(declaration, "$Predicate Changed;");
        snapshot = index.scan(projects, Map.of(), grammar, true);
        check(snapshot.documents().get(declaration).symbols.getFirst().name.equals("Changed"),
                "Reindex sees external file changes");
        log.trace("Removing fixture file {}", declaration);
        Files.delete(declaration);
        snapshot = index.scan(projects, Map.of(), grammar, false);
        check(!snapshot.documents().containsKey(declaration), "Deleted files leave the project index");
        ElogSymbols.Document standalone = ElogProjectIndex.parse(temporary.resolve("standalone.elog"), "", grammar);
        check(snapshot.context(standalone, "").size() == 1, "Unregistered files use standalone context");
        ElogSymbols.Document syslibFile = snapshot.documents().get(library.resolve("common.elog"));
        check(snapshot.context(syslibFile, "").stream().noneMatch(document -> document.path.startsWith(other)),
                "Opening a shared syslib directly does not select an unrelated project");
        check(snapshot.projectFor(syslibFile.path, parent.id()) == parent,
                "Navigation into syslib retains the originating project context");
        Path config = temporary.resolve("settings/ElogProjects.json");
        ElogProjectIndex.writeProjects(config, projects);
        check(ElogProjectIndex.readProjects(config).equals(projects), "Project registrations round-trip through JSON");
        ElogProjectIndex.Project missing = new ElogProjectIndex.Project("missing", "Missing", List.of(temporary.resolve("missing")), null);
        snapshot = index.scan(List.of(missing), Map.of(), grammar, false);
        check(!snapshot.statuses().get("missing").errors().isEmpty(), "Unavailable project directories report an indexing error");

        ElogProjectIndex.Project overlapping = new ElogProjectIndex.Project("overlap", "Overlap", List.of(root), nested);
        snapshot = index.scan(List.of(overlapping), Map.of(), grammar, false);
        ElogSymbols.Document overlapFile = ElogProjectIndex.parse(root.resolve("editing.elog"), "", grammar);
        check(snapshot.context(overlapFile, "").stream()
                        .filter(document -> document.path.equals(nested.resolve("nested.elog"))).count() == 1,
                "A syslib inside the project is indexed once");
    }

    private void multiDirectoryChecks() throws IOException {
        Path base = temporary.resolve("multiple directories");
        Path first = base.resolve("first");
        Path second = base.resolve("second");
        Path nested = first.resolve("nested");
        Path returned = nested.resolve("returned");
        Path library = base.resolve("syslib");
        Path secondFile = second.resolve("sub/second.elog");
        Path returnedFile = returned.resolve("returned.elog");
        write(first.resolve("first.elog"), "$Predicate FirstDirectory;");
        write(secondFile, "$Predicate SecondDirectory;");
        write(nested.resolve("nested.elog"), "$Predicate NestedDirectory;");
        write(returnedFile, "$Predicate ReturnedDirectory;");
        write(library.resolve("common.elog"), "$Predicate SharedLibrary;");
        ElogProjectIndex.Project project = new ElogProjectIndex.Project("multi", "Multiple directories",
                List.of(first, second, second.resolve("sub"), returned), library);
        ElogProjectIndex.Project child = new ElogProjectIndex.Project("nested", "Nested", List.of(nested), null);
        List<ElogProjectIndex.Project> projects = List.of(project, child);
        ElogProjectIndex index = new ElogProjectIndex();
        ElogProjectIndex.Snapshot snapshot = index.scan(projects, Map.of(), grammar, false);
        check(snapshot.projectFor(first.resolve("edit.elog"), "") == project
                        && snapshot.projectFor(secondFile, "") == project,
                "Either disjoint source directory selects the same project");
        check(snapshot.projectFor(nested.resolve("nested.elog"), "") == child
                        && snapshot.projectFor(returnedFile, "") == project
                        && ElogProjectIndex.enclosingProject(List.of(child, project), returnedFile) == project,
                "The most specific directory wins across all roots, independently of registration order");
        check(snapshot.statuses().get(project.id()).files() == 4 && snapshot.statuses().get(child.id()).files() == 1,
                "Overlapping source directories count each file once and respect nested project boundaries");
        ElogSymbols.Document current = ElogProjectIndex.parse(first.resolve("editing.elog"), "item:SecondDirectory;", grammar);
        List<ElogSymbols.Document> context = snapshot.context(current, "");
        ElogAssistance.Result definition = new ElogAssistance(context).query(current, "definition", 8);
        check(definition.items().size() == 1 && definition.items().getFirst().location().file().equals(secondFile),
                "Definition navigation finds a declaration in another source directory");
        check(context.stream().anyMatch(document -> document.path.equals(returnedFile))
                        && context.stream().noneMatch(document -> document.path.equals(nested.resolve("nested.elog"))),
                "An explicitly registered deeper directory rejoins its project across an intervening project");
        ElogSymbols.Document reverse = ElogProjectIndex.parse(second.resolve("editing.elog"), "item:Fi", grammar);
        List<ElogSymbols.Document> reverseContext = snapshot.context(reverse, "");
        check(has(new ElogAssistance(reverseContext).query(reverse, "complete", reverse.source.length()), "FirstDirectory"),
                "Completion sees other project directories from either direction");
        check(reverseContext.stream().anyMatch(document -> document.path.equals(library.resolve("common.elog"))),
                "All project source directories share the configured syslib");
        snapshot = index.snapshot(projects, Map.of(secondFile, "$Predicate UnsavedSecond;"), grammar);
        check(snapshot.context(current, "").stream().anyMatch(document -> document.path.equals(secondFile)
                        && document.symbols.getFirst().name.equals("UnsavedSecond")),
                "Unsaved buffers in another source directory contribute to assistance");
        ElogProjectIndex.Project reduced = new ElogProjectIndex.Project(project.id(), project.name(), List.of(first), library);
        snapshot = index.scan(List.of(reduced, child), Map.of(), grammar, false);
        check(!snapshot.documents().containsKey(secondFile)
                        && snapshot.projectFor(secondFile, "") == null
                        && snapshot.projectFor(returnedFile, "") == child,
                "Removing a directory updates the index and recomputes file ownership");

        Path config = base.resolve("settings/ElogProjects.json");
        ElogProjectIndex.writeProjects(config, projects);
        check(ElogProjectIndex.readProjects(config).equals(projects), "Multiple source directories round-trip through JSON");
        ObjectMapper json = new ObjectMapper();
        ObjectNode saved = (ObjectNode) json.readTree(Files.readString(config));
        check(saved.path("version").asInt() == 2 && saved.path("projects").get(0).path("roots").size() == 4
                        && !saved.path("projects").get(0).has("root"),
                "New configuration stores a directory array");
        ObjectNode duplicate = saved.withArray("projects").addObject();
        duplicate.put("id", "duplicate");
        duplicate.put("name", "Duplicate");
        duplicate.putArray("roots").add(second.toString());
        write(config, json.writeValueAsString(saved));
        checkProjectConfigurationRejected(config, "A source directory cannot belong to two projects");

        ObjectNode legacy = json.createObjectNode();
        legacy.put("version", 1);
        ObjectNode entry = legacy.putArray("projects").addObject();
        entry.put("id", "legacy");
        entry.put("name", "Legacy");
        entry.put("root", first.toString());
        entry.put("syslib", library.toString());
        write(config, json.writeValueAsString(legacy));
        List<ElogProjectIndex.Project> migrated = ElogProjectIndex.readProjects(config);
        check(migrated.size() == 1 && migrated.getFirst().roots().equals(List.of(first))
                        && migrated.getFirst().syslib().equals(library),
                "Legacy single-directory configuration migrates without losing syslib");
        ElogProjectIndex.writeProjects(config, migrated);
        check(ElogProjectIndex.readProjects(config).equals(migrated),
                "Migrated projects persist in the new format");
        entry.putArray("roots");
        write(config, json.writeValueAsString(legacy));
        checkProjectConfigurationRejected(config, "An empty directory array is rejected even when a legacy root is present");
    }

    private void checkProjectConfigurationRejected(Path file, String description) throws IOException {
        boolean rejected = false;
        try {
            ElogProjectIndex.readProjects(file);
        } catch (IOException ex) {
            rejected = true;
        }
        check(rejected, description);
    }

    private ElogSymbols.Document document(String file, String source) {
        return ElogProjectIndex.parse(temporary.resolve(file), source, grammar);
    }

    private ElogAssistance.Result assist(String kind, String marked, ElogSymbols.Document... additional) {
        int offset = marked.indexOf('§');
        if (offset < 0) throw new IllegalArgumentException("Missing caret marker");
        ElogSymbols.Document current = document("current.elog", marked.replace("§", ""));
        List<ElogSymbols.Document> documents = new ArrayList<>(List.of(additional));
        documents.add(current);
        return new ElogAssistance(documents).query(current, kind, offset);
    }

    private static boolean has(ElogAssistance.Result result, String name) {
        return result.items().stream().anyMatch(item -> item.insertText().equals(name));
    }

    private void check(boolean condition, String description) {
        report.add((condition ? "PASS " : "FAIL ") + description);
        if (!condition) failures++;
        log.info("{} {}", condition ? "PASS" : "FAIL", description);
    }

    private static void copy(Path source, Path target) throws IOException {
        log.trace("Copying grammar fixture {} to {}", source, target);
        Files.createDirectories(target.getParent());
        Files.copy(source, target);
    }

    private static void write(Path file, String source) throws IOException {
        log.trace("Writing Elog fixture {}", file);
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
    }

    private void finish() throws IOException {
        Path reports = WORKING_DIR.resolve("test_reports");
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
        Path output = reports.resolve(timestamp + "_elog_assistance.txt");
        log.trace("Writing assistance report {}", output);
        Files.createDirectories(reports);
        Files.writeString(output, String.join("\n", report) + "\nFailures: " + failures + "\n");
        log.info("Report: {}", output);
        if (temporary != null) {
            log.trace("Removing temporary assistance fixture tree {}", temporary);
            try (Stream<Path> paths = Files.walk(temporary)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
