package com.sodol.poc.java_renaming;

import ch.qos.logback.classic.Level;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.expr.Name;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Renames classes implementing DS_Settings from *Settings to *Cfg.
 * 
 * Phase 1: Discover all target classes
 * Phase 2: Build rename map (OldName -> NewName)
 * Phase 3: Update all references in all files
 * Phase 4: Rename class declarations
 * Phase 5: Rename files
 */
public class ClassRenamer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");

    private static final Set<String> TARGET_INTERFACES = Set.of(
            "DS_Settings",
            "DS_SingleRowSettings",
            "DS_SingleRecordFromMultiRow",
            "DS_MultiRowCollection"
    );

    // Map: simple name -> new simple name
    private static final Map<String, String> renameMap = new LinkedHashMap<>();
    
    // Map: simple name -> file path
    private static final Map<String, Path> classToFile = new HashMap<>();
    
    // Map: FQCN -> new FQCN
    private static final Map<String, String> fqcnRenameMap = new HashMap<>();

    private static boolean dryRun = true;

    public static void main(String[] args) {
        try {
            AppLogger.initializeWithConsole(WORKING_DIR, ClassRenamer.class, Level.INFO);

            // Check for --apply flag
            for (String arg : args) {
                if ("--apply".equals(arg)) {
                    dryRun = false;
                }
            }

            if (dryRun) {
                log.info("=== DRY RUN MODE === (use --apply to actually rename)");
            } else {
                log.info("=== APPLY MODE === (changes will be written to disk)");
            }

            StaticJavaParser.getParserConfiguration()
                    .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17);

            Path sourceRoot = Path.of("src/main/java");
            
            // Phase 1: Discover target classes
            log.info("Phase 1: Discovering classes implementing DS_Settings...");
            discoverTargetClasses(sourceRoot);
            log.info("Found {} classes to rename", renameMap.size());

            if (renameMap.isEmpty()) {
                log.info("No classes to rename. Done.");
                return;
            }

            // Log the rename map
            log.info("Rename map:");
            for (var entry : renameMap.entrySet()) {
                log.info("  {} -> {}", entry.getKey(), entry.getValue());
            }

            // Phase 2: Update all references in all files
            log.info("Phase 2: Updating references in all files...");
            List<Path> allJavaFiles = findAllJavaFiles(sourceRoot);
            int filesModified = 0;
            for (Path javaFile : allJavaFiles) {
                if (updateReferences(javaFile)) {
                    filesModified++;
                }
            }
            log.info("Modified {} files", filesModified);

            // Phase 3: Rename class declarations and files
            log.info("Phase 3: Renaming class declarations and files...");
            renameClassDeclarationsAndFiles();

            log.info("Done.");
        } catch (Exception e) {
            log.error("Fatal error", e);
        }
    }

    private static void discoverTargetClasses(Path sourceRoot) throws IOException {
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            files.filter(p -> p.toString().endsWith(".java"))
                 .forEach(ClassRenamer::checkForTargetClass);
        }
    }

    private static void checkForTargetClass(Path javaFile) {
        try {
            CompilationUnit cu = StaticJavaParser.parse(javaFile);
            String packageName = cu.getPackageDeclaration()
                    .map(pd -> pd.getNameAsString())
                    .orElse("");

            cu.findAll(ClassOrInterfaceDeclaration.class).forEach(cls -> {
                for (ClassOrInterfaceType impl : cls.getImplementedTypes()) {
                    if (TARGET_INTERFACES.contains(impl.getNameAsString())) {
                        String simpleName = cls.getNameAsString();
                        
                        // Only rename if name contains "Settings"
                        if (simpleName.contains("Settings")) {
                            String newName = simpleName.replace("Settings", "Cfg");
                            renameMap.put(simpleName, newName);
                            classToFile.put(simpleName, javaFile);
                            
                            String fqcn = packageName.isEmpty() ? simpleName : packageName + "." + simpleName;
                            String newFqcn = packageName.isEmpty() ? newName : packageName + "." + newName;
                            fqcnRenameMap.put(fqcn, newFqcn);
                        }
                        break;
                    }
                }
            });
        } catch (Exception e) {
            log.warn("Failed to parse {}: {}", javaFile, e.getMessage());
        }
    }

    private static List<Path> findAllJavaFiles(Path sourceRoot) throws IOException {
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private static boolean updateReferences(Path javaFile) {
        try {
            String originalContent = Files.readString(javaFile);
            CompilationUnit cu = StaticJavaParser.parse(javaFile);
            LexicalPreservingPrinter.setup(cu);

            boolean modified = false;

            // Update imports
            for (ImportDeclaration imp : cu.getImports()) {
                String importName = imp.getNameAsString();
                for (var entry : fqcnRenameMap.entrySet()) {
                    if (importName.equals(entry.getKey())) {
                        imp.setName(entry.getValue());
                        modified = true;
                        log.debug("  Updated import in {}: {} -> {}", javaFile.getFileName(), entry.getKey(), entry.getValue());
                    }
                }
            }

            // Update type references (variable types, method params, return types, generics)
            for (ClassOrInterfaceType type : cu.findAll(ClassOrInterfaceType.class)) {
                String typeName = type.getNameAsString();
                if (renameMap.containsKey(typeName)) {
                    type.setName(renameMap.get(typeName));
                    modified = true;
                    log.debug("  Updated type ref in {}: {} -> {}", javaFile.getFileName(), typeName, renameMap.get(typeName));
                }
            }

            // Update constructor calls (new FooSettings())
            for (ObjectCreationExpr newExpr : cu.findAll(ObjectCreationExpr.class)) {
                String typeName = newExpr.getType().getNameAsString();
                if (renameMap.containsKey(typeName)) {
                    newExpr.getType().setName(renameMap.get(typeName));
                    modified = true;
                    log.debug("  Updated constructor in {}: new {} -> new {}", javaFile.getFileName(), typeName, renameMap.get(typeName));
                }
            }

            if (modified) {
                String newContent = LexicalPreservingPrinter.print(cu);
                if (!dryRun) {
                    Files.writeString(javaFile, newContent);
                }
                log.info("  Updated references in: {}", javaFile);
                return true;
            }
        } catch (Exception e) {
            log.warn("Failed to update {}: {}", javaFile, e.getMessage());
        }
        return false;
    }

    private static void renameClassDeclarationsAndFiles() {
        for (var entry : classToFile.entrySet()) {
            String oldName = entry.getKey();
            String newName = renameMap.get(oldName);
            Path filePath = entry.getValue();

            try {
                String content = Files.readString(filePath);
                CompilationUnit cu = StaticJavaParser.parse(filePath);
                LexicalPreservingPrinter.setup(cu);

                // Find and rename the class declaration
                for (ClassOrInterfaceDeclaration cls : cu.findAll(ClassOrInterfaceDeclaration.class)) {
                    if (cls.getNameAsString().equals(oldName)) {
                        cls.setName(newName);
                        
                        // Also rename constructors
                        for (ConstructorDeclaration ctor : cls.getConstructors()) {
                            ctor.setName(newName);
                        }
                        
                        log.info("  Renamed class: {} -> {}", oldName, newName);
                    }
                }

                String newContent = LexicalPreservingPrinter.print(cu);
                
                // Calculate new file path
                String fileName = filePath.getFileName().toString();
                String newFileName = fileName.replace(oldName, newName);
                Path newFilePath = filePath.getParent().resolve(newFileName);

                if (!dryRun) {
                    // Write content to new file
                    Files.writeString(newFilePath, newContent);
                    
                    // Delete old file if name changed
                    if (!filePath.equals(newFilePath)) {
                        Files.delete(filePath);
                    }
                }
                
                log.info("  Renamed file: {} -> {}", fileName, newFileName);
            } catch (Exception e) {
                log.error("Failed to rename {}: {}", filePath, e.getMessage());
            }
        }
    }
}
