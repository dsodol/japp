package com.sodol.japp.elog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.*;

/** Project configuration and incremental source index. All instance methods run on one worker. */
public final class ElogProjectIndex {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    public record Project(String id, String name, List<Path> roots, Path syslib) {
        public Project {
            if (roots == null || roots.isEmpty()) {
                throw new IllegalArgumentException("An Elog project needs at least one source directory.");
            }
            Set<Path> normalized = new LinkedHashSet<>();
            for (Path root : roots) normalized.add(Objects.requireNonNull(root).toAbsolutePath().normalize());
            roots = List.copyOf(normalized);
            if (syslib != null) syslib = syslib.toAbsolutePath().normalize();
        }
    }
    public record Status(int files, List<String> errors) {
        public String summary() {
            return files + " files" + (errors.isEmpty() ? " indexed" : "; " + errors.size() + " errors");
        }
    }
    private record Cached(FileTime modified, long size, ElogSymbols.Document document) {}

    public record Snapshot(List<Project> projects, Map<Path, ElogSymbols.Document> documents,
                           Map<String, Status> statuses) {
        public static Snapshot empty() { return new Snapshot(List.of(), Map.of(), Map.of()); }

        public Project projectFor(Path file, String preferredId) {
            Project rootProject = enclosingProject(projects, file);
            if (rootProject != null) return rootProject;
            for (Project project : projects) {
                if (project.id().equals(preferredId) && inside(file, project.syslib())) return project;
            }
            return null;
        }

        public List<ElogSymbols.Document> context(ElogSymbols.Document current, String preferredId) {
            Project project = projectFor(current.path, preferredId);
            Path library = null;
            if (project == null) {
                for (Project candidate : projects) {
                    if (inside(current.path, candidate.syslib())
                            && (library == null || candidate.syslib().getNameCount() > library.getNameCount())) {
                        library = candidate.syslib();
                    }
                }
            }
            List<ElogSymbols.Document> result = new ArrayList<>();
            for (ElogSymbols.Document document : documents.values()) {
                if (Objects.equals(document.path, current.path)) continue;
                if (project != null) {
                    if (project.equals(enclosingProject(projects, document.path)) || inside(document.path, project.syslib())) {
                        result.add(document);
                    }
                } else if (inside(document.path, library)) result.add(document);
            }
            result.add(current);
            return List.copyOf(result);
        }
    }

    private final Map<Path, Cached> disk = new LinkedHashMap<>();
    private final Map<Path, ElogSymbols.Document> buffers = new HashMap<>();
    private ElogGrammar definition;
    private Map<String, Status> statuses = Map.of();

    public static Project enclosingProject(List<Project> projects, Path file) {
        Project selected = null;
        int selectedDepth = -1;
        if (file == null) return null;
        for (Project project : projects) {
            for (Path root : project.roots()) {
                if (file.startsWith(root) && root.getNameCount() > selectedDepth) {
                    selected = project;
                    selectedDepth = root.getNameCount();
                }
            }
        }
        return selected;
    }

    private static boolean inside(Path file, Path directory) {
        return file != null && directory != null && file.startsWith(directory);
    }

    public static List<Project> readProjects(Path file) throws IOException {
        log.trace("Reading Elog project configuration {}", file);
        if (!Files.exists(file)) return List.of();
        JsonNode root = JSON.readTree(Files.readString(file));
        if (root == null || !root.path("projects").isArray()) throw new IOException("Invalid Elog projects file: " + file);
        List<Project> projects = new ArrayList<>();
        for (JsonNode node : root.path("projects")) {
            String id = required(node, "id");
            String name = required(node, "name");
            List<Path> directories = readRoots(node);
            String library = node.path("syslib").asText("");
            Path syslib = library.isBlank() ? null : Path.of(library);
            projects.add(new Project(id, name, directories, syslib));
        }
        validateProjects(projects);
        return List.copyOf(projects);
    }

    private static List<Path> readRoots(JsonNode project) throws IOException {
        JsonNode roots = project.get("roots");
        if (roots == null) return List.of(Path.of(required(project, "root")));
        if (!roots.isArray() || roots.isEmpty()) {
            throw new IOException("An Elog project needs at least one source directory.");
        }
        List<Path> result = new ArrayList<>();
        for (JsonNode root : roots) {
            if (!root.isTextual() || root.asText().isBlank()) {
                throw new IOException("Invalid Elog project source directory.");
            }
            result.add(Path.of(root.asText()));
        }
        return result;
    }

    private static void validateProjects(List<Project> projects) throws IOException {
        Set<String> ids = new HashSet<>();
        Map<Path, String> owners = new HashMap<>();
        for (Project project : projects) {
            if (!ids.add(project.id())) throw new IOException("Duplicate Elog project: " + project.name());
            for (Path root : project.roots()) {
                String previous = owners.putIfAbsent(root, project.name());
                if (previous != null) {
                    throw new IOException("Source directory " + root + " is already registered as " + previous);
                }
            }
        }
    }

    private static String required(JsonNode node, String key) throws IOException {
        String value = node.path(key).asText("");
        if (value.isBlank()) throw new IOException("Elog project is missing " + key);
        return value;
    }

    public static void writeProjects(Path file, List<Project> projects) throws IOException {
        validateProjects(projects);
        ObjectNode root = JSON.createObjectNode();
        root.put("version", 2);
        ArrayNode entries = root.putArray("projects");
        for (Project project : projects) {
            ObjectNode entry = entries.addObject();
            entry.put("id", project.id());
            entry.put("name", project.name());
            ArrayNode roots = entry.putArray("roots");
            for (Path directory : project.roots()) roots.add(directory.toString());
            entry.put("syslib", project.syslib() == null ? "" : project.syslib().toString());
        }
        log.trace("Writing Elog project configuration {}", file);
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), ".elog-projects-", ".tmp");
        try {
            Files.writeString(temporary, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n");
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public Snapshot scan(List<Project> projects, Map<Path, String> openBuffers, ElogGrammar grammar, boolean force) {
        prepare(grammar);
        LinkedHashSet<Path> paths = new LinkedHashSet<>();
        Map<String, List<String>> errors = new LinkedHashMap<>();
        for (Project project : projects) {
            List<String> projectErrors = new ArrayList<>();
            errors.put(project.id(), projectErrors);
            for (Path root : project.roots()) scanRoot(root, project, projects, false, paths, projectErrors);
            if (project.syslib() != null) scanRoot(project.syslib(), project, projects, true, paths, projectErrors);
        }
        Map<Path, String> failures = new HashMap<>();
        for (Path path : paths) {
            if (Thread.currentThread().isInterrupted()) break;
            try {
                log.trace("Reading Elog index file metadata {}", path);
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                Cached previous = disk.get(path);
                if (force || previous == null || previous.size() != attributes.size()
                        || !previous.modified().equals(attributes.lastModifiedTime())) {
                    String source = normalize(ElogFile.read(path).text());
                    ElogSymbols.Document document = parse(path, source, grammar);
                    disk.put(path, new Cached(attributes.lastModifiedTime(), attributes.size(), document));
                }
            } catch (IOException | RuntimeException | StackOverflowError ex) {
                log.warn("Cannot index Elog file {}", path, ex);
                failures.put(path, path + ": " + ex.getMessage());
                disk.remove(path);
            }
        }
        disk.keySet().retainAll(paths);
        Map<String, Status> nextStatuses = new LinkedHashMap<>();
        for (Project project : projects) {
            int count = 0;
            for (Path path : paths) {
                if (!project.equals(enclosingProject(projects, path)) && !inside(path, project.syslib())) continue;
                if (disk.containsKey(path)) count++;
                if (failures.containsKey(path)) errors.get(project.id()).add(failures.get(path));
            }
            nextStatuses.put(project.id(), new Status(count, List.copyOf(errors.get(project.id()))));
        }
        statuses = Map.copyOf(nextStatuses);
        return snapshot(projects, openBuffers, grammar);
    }

    private void scanRoot(Path root, Project project, List<Project> projects, boolean library,
                          Set<Path> files, List<String> errors) {
        log.trace("Scanning Elog {} directory {}", library ? "syslib" : "project", root);
        try {
            if (!Files.isDirectory(root)) throw new IOException("Directory is unavailable: " + root);
            Path physicalRoot = root.toRealPath();
            Files.walkFileTree(physicalRoot, new ProjectVisitor(root, physicalRoot, project, projects, library, files, errors));
        } catch (IOException | SecurityException ex) {
            errors.add(root + ": " + ex.getMessage());
            log.warn("Cannot scan Elog directory {}", root, ex);
        }
    }

    private static final class ProjectVisitor extends SimpleFileVisitor<Path> {
        private final Path logicalRoot;
        private final Path physicalRoot;
        private final Project project;
        private final List<Project> projects;
        private final boolean library;
        private final Set<Path> files;
        private final List<String> errors;

        ProjectVisitor(Path logicalRoot, Path physicalRoot, Project project, List<Project> projects,
                       boolean library, Set<Path> files, List<String> errors) {
            this.logicalRoot = logicalRoot;
            this.physicalRoot = physicalRoot;
            this.project = project;
            this.projects = projects;
            this.library = library;
            this.files = files;
            this.errors = errors;
        }

        private Path logical(Path path) { return logicalRoot.resolve(physicalRoot.relativize(path)); }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
            if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
            if (directory.getFileName() != null && directory.getFileName().toString().equals(".git")) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            if (!library && !project.equals(enclosingProject(projects, logical(directory)))) return FileVisitResult.SKIP_SUBTREE;
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            if (attributes.isRegularFile() && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".elog")) {
                files.add(ElogFile.canonicalPath(logical(file)));
            }
            return Thread.currentThread().isInterrupted() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException exception) {
            errors.add(file + ": " + exception.getMessage());
            log.warn("Cannot inspect Elog project entry {}", file, exception);
            return FileVisitResult.CONTINUE;
        }
    }

    private void prepare(ElogGrammar grammar) {
        if (definition == grammar) return;
        definition = grammar;
        disk.clear();
        buffers.clear();
    }

    public Snapshot snapshot(List<Project> projects, Map<Path, String> openBuffers, ElogGrammar grammar) {
        prepare(grammar);
        Map<Path, ElogSymbols.Document> documents = new LinkedHashMap<>();
        for (Map.Entry<Path, Cached> entry : disk.entrySet()) documents.put(entry.getKey(), entry.getValue().document());
        buffers.keySet().retainAll(openBuffers.keySet());
        for (Map.Entry<Path, String> entry : openBuffers.entrySet()) {
            ElogSymbols.Document document = buffers.get(entry.getKey());
            if (document == null || !document.source.equals(entry.getValue())) {
                document = parse(entry.getKey(), entry.getValue(), grammar);
                buffers.put(entry.getKey(), document);
            }
            documents.put(entry.getKey(), document);
        }
        return new Snapshot(List.copyOf(projects), Collections.unmodifiableMap(documents), statuses);
    }

    public static ElogSymbols.Document parse(Path file, String source, ElogGrammar grammar) {
        return ElogSymbols.analyze(file, grammar.analyze(source));
    }

    public static String normalize(String source) {
        return source.replace("\r\n", "\n").replace('\r', '\n');
    }
}
