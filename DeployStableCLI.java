import ch.qos.logback.classic.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Scanner;
import java.util.stream.Stream;

/**
 * Deploys stable-built apps to deployment directories.
 *
 * <p>Builds stable versions first (via BuildStableCLI), then copies
 * exe, jar, lib/, data/ to deployment dirs. Generates ini files
 * with deployment paths if they don't already exist.
 *
 * <h2>Usage</h2>
 * <pre>
 * deploy.cmd                  (deploy all apps)
 * deploy.cmd RedaktorApp      (deploy one app, by key or class name)
 * </pre>
 *
 * <h2>Deployment Targets</h2>
 * <ul>
 *   <li>C:\Misc\ds_apps (primary)</li>
 *   <li>Z:\distr\ds_apps (distributable copy)</li>
 * </ul>
 */
public class DeployStableCLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path DEPLOY_PRIMARY = Path.of("C:\\Misc\\ds_apps");
    private static final Path DEPLOY_SECONDARY = Path.of("Z:\\distr\\ds_apps");
    private static final List<Path> DEPLOY_TARGETS = List.of(DEPLOY_PRIMARY, DEPLOY_SECONDARY);
    private static final String DEPLOY_WD = "C:\\Misc\\ds_apps";

    public static void main(String[] args) {
        BuildStableCLI.AppLogger.initializeWithConsole(
                BuildStableCLI.WORKING_DIR, DeployStableCLI.class, Level.INFO);

        try {
            // Resolve which apps to deploy
            List<BuildStableCLI.AppInfo> apps;
            if (args.length >= 1) {
                apps = List.of(BuildStableCLI.readAppInfo(args[0]));
            } else {
                apps = BuildStableCLI.readAllAppInfos();
            }

            if (apps.isEmpty()) {
                log.error("No apps found in apps.json");
                System.exit(1);
            }

            // Build stable for each app
            log.info("Building stable versions...");
            for (BuildStableCLI.AppInfo app : apps) {
                BuildStableCLI.buildStable(app);
            }
            log.info("All stable builds complete.");

            // Print summary and ask for confirmation
            System.out.println();
            System.out.println("Will deploy to:");
            for (Path target : DEPLOY_TARGETS) {
                System.out.println("  " + target);
            }
            System.out.println();
            System.out.println("Apps:");
            for (BuildStableCLI.AppInfo app : apps) {
                System.out.println("  " + app.exeName() + " (" + app.mainClass() + ")");
            }
            System.out.println();
            System.out.println("Will copy: lib/, data/, exe, jar for each app.");
            System.out.println("INI files created only if not already present at destination.");
            System.out.println();
            System.out.print("Proceed? (y/n) ");

            Scanner scanner = new Scanner(System.in);
            String answer = scanner.nextLine().trim().toLowerCase();
            if (!answer.equals("y")) {
                log.info("Aborted by user.");
                System.exit(0);
            }

            // Deploy to each target
            for (Path target : DEPLOY_TARGETS) {
                deploy(target, apps);
            }

            log.info("Deployment complete!");
            System.exit(0);

        } catch (Exception e) {
            log.error("Deployment failed: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    private static void deploy(Path target, List<BuildStableCLI.AppInfo> apps) throws Exception {
        log.info("Deploying to: {}", target);

        Files.createDirectories(target);

        // Copy lib/
        Path destLib = target.resolve("lib");
        log.info("Copying lib/ to {}", destLib);
        copyDirRecursively(BuildStableCLI.LIB_DIR, destLib);

        // Copy data/
        Path destData = target.resolve("data");
        log.info("Copying data/ to {}", destData);
        copyDirRecursively(BuildStableCLI.DATA_DIR, destData);

        // Deploy each app
        for (BuildStableCLI.AppInfo app : apps) {
            deployApp(target, app);
        }
    }

    private static void deployApp(Path target, BuildStableCLI.AppInfo app) throws IOException {
        // Copy exe
        Path srcExe = BuildStableCLI.STABLE_DIR.resolve(app.exeName() + ".exe");
        Path destExe = target.resolve(app.exeName() + ".exe");
        if (Files.exists(srcExe)) {
            Files.copy(srcExe, destExe, StandardCopyOption.REPLACE_EXISTING);
            log.info("  Copied exe: {}", destExe);
        } else {
            log.warn("  Exe not found in stable/: {}", srcExe.getFileName());
        }

        // Copy jar
        Path srcJar = BuildStableCLI.STABLE_DIR.resolve(app.mainClass() + ".jar");
        Path destJar = target.resolve(app.mainClass() + ".jar");
        if (Files.exists(srcJar)) {
            Files.copy(srcJar, destJar, StandardCopyOption.REPLACE_EXISTING);
            log.info("  Copied jar: {}", destJar);
        } else {
            log.warn("  JAR not found in stable/: {}", srcJar.getFileName());
        }

        // Generate ini only if not present
        Path destIni = target.resolve(app.exeName() + ".ini");
        if (!Files.exists(destIni)) {
            String libPath = target.resolve("lib").toAbsolutePath().toString();
            String jarAbsPath = target.resolve(app.mainClass() + ".jar").toAbsolutePath().toString();
            String iniContent = BuildStableCLI.generateIni(
                    app.mainClass(), libPath, jarAbsPath, DEPLOY_WD, "--no-debug-api");
            Files.writeString(destIni, iniContent);
            log.info("  Created ini: {}", destIni);
        } else {
            log.info("  INI exists, not overwriting: {}", destIni);
        }
    }

    private static void copyDirRecursively(Path src, Path dest) throws IOException {
        try (Stream<Path> walk = Files.walk(src)) {
            walk.forEach(source -> {
                Path relative = src.relativize(source);
                Path targetPath = dest.resolve(relative);
                try {
                    if (Files.isDirectory(source)) {
                        Files.createDirectories(targetPath);
                    } else {
                        Files.createDirectories(targetPath.getParent());
                        Files.copy(source, targetPath, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException e) {
                    throw new RuntimeException("Failed to copy: " + source + " -> " + targetPath, e);
                }
            });
        }
    }
}
