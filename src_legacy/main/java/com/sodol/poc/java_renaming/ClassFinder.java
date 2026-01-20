package com.sodol.poc.java_renaming;

import ch.qos.logback.classic.Level;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * CLI utility to find classes implementing DS_Settings or its sub-interfaces.
 * 
 * Usage: java -cp "lib/*" src/main/java/com/sodol/poc/java_renaming/ClassFinder.java [sourceDir]
 * 
 * Default source directory: src/main/java
 */
public class ClassFinder {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");

    private static final Set<String> TARGET_INTERFACES = Set.of(
            "DS_Settings",
            "DS_SingleRowSettings",
            "DS_SingleRecordFromMultiRow",
            "DS_MultiRowCollection"
    );

    public static void main(String[] args) {
        try {
            AppLogger.initializeWithConsole(WORKING_DIR, ClassFinder.class, Level.INFO);

            // Configure JavaParser for Java 17
            StaticJavaParser.getParserConfiguration()
                    .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17);

            Path sourceRoot = args.length > 0 ? Path.of(args[0]) : Path.of("src/main/java");
            log.info("Searching for DS_Settings implementations in: {}", sourceRoot.toAbsolutePath());

            List<FoundClass> results = new ArrayList<>();
            int fileCount = 0;
            int parseErrors = 0;

            try (Stream<Path> files = Files.walk(sourceRoot)) {
                List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
                log.info("Found {} Java files to scan", javaFiles.size());
                
                for (Path javaFile : javaFiles) {
                    fileCount++;
                    if (!processFile(javaFile, results)) {
                        parseErrors++;
                    }
                }
            }

            log.info("Scanned {} files ({} parse errors)", fileCount, parseErrors);
            log.info("=== Summary ===");
            log.info("Found {} classes implementing DS_Settings hierarchy", results.size());

            for (FoundClass fc : results) {
                log.info("  {} -> {}", fc.simpleName, fc.implementedInterface);
            }
            
            log.info("Done.");
        } catch (Exception e) {
            log.error("Fatal error", e);
        }
    }

    private static boolean processFile(Path javaFile, List<FoundClass> results) {
        try {
            CompilationUnit cu = StaticJavaParser.parse(javaFile);

            cu.findAll(ClassOrInterfaceDeclaration.class).forEach(cls -> {
                for (ClassOrInterfaceType impl : cls.getImplementedTypes()) {
                    String implName = impl.getNameAsString();
                    if (TARGET_INTERFACES.contains(implName)) {
                        String packageName = cu.getPackageDeclaration()
                                .map(pd -> pd.getNameAsString())
                                .orElse("");
                        String simpleName = cls.getNameAsString();
                        String fqcn = packageName.isEmpty() ? simpleName : packageName + "." + simpleName;

                        log.debug("Found: {} implements {} ({})", simpleName, implName, javaFile);

                        results.add(new FoundClass(fqcn, simpleName, javaFile, implName));
                    }
                }
            });
            return true;
        } catch (Exception e) {
            log.warn("Failed to parse {}: {}", javaFile, e.getMessage());
            return false;
        }
    }

    record FoundClass(String fqcn, String simpleName, Path filePath, String implementedInterface) {}
}
