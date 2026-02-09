package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextRun;
import com.sodol.japp.dsml.struct.DsmlStructDocument;
import com.sodol.japp.ui.GdiOffscreenDrawingSurface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Headless test for DsmlDocument rendering and selection.
 * Scenarios:
 * 1. Render document
 * 2. Select single character with simulated mouse
 * 3. Select across two SoftPars (cross-paragraph selection)
 */
public class TestDsmlSelection {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final int DEFAULT_WIDTH = 800;

    private static Path runOutputDir;

    public static void main(String[] args) throws Exception {
        initRun();

        scenario_01_render();
        scenario_02_selection_single_char();
        scenario_03_selection_cross_softpar();

        log.info("All scenarios complete. Output: {}", runOutputDir);
    }

    // ============================================================
    // INFRASTRUCTURE
    // ============================================================

    private static void initRun() throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.INFO);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
        runOutputDir = WORKING_DIR.resolve("test_reports")
                .resolve("TestDsmlSelection")
                .resolve(timestamp);
        Files.createDirectories(runOutputDir);

        log.info("Run output dir: {}", runOutputDir);
    }

    private static DsmlStructDocument createAndMeasureDocument(GdiOffscreenDrawingSurface surface) {
        DsmlStructDocument doc = new DsmlStructDocument(surface);
        doc.initNewEmptyDocument();
        doc.setShowBorder(false);
        doc.calcDimensions();
        return doc;
    }

    private static GdiOffscreenDrawingSurface resizeSurfaceToDocument(
            GdiOffscreenDrawingSurface surface, DsmlStructDocument doc, int width) {
        int docHeight = doc.getOuterArea().getHeight();
        log.trace("Document height: {} px", docHeight);

        if (docHeight <= 0) {
            log.error("Document height is {} - nothing to render", docHeight);
            return null;
        }

        surface.resize(width, docHeight);
        doc.calcDimensions();
        return surface;
    }

    private static void savePng(GdiOffscreenDrawingSurface surface, String filename) throws Exception {
        int width = surface.getPhysicalWidth();
        int height = surface.getPhysicalHeight();

        int[] pixels = surface.getPixels().toArray(ValueLayout.JAVA_INT);

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);

        Path outputPath = runOutputDir.resolve(filename);
        ImageIO.write(image, "PNG", outputPath.toFile());
        log.info("Saved: {} ({} bytes)", outputPath, Files.size(outputPath));
    }

    // ============================================================
    // SCENARIOS
    // ============================================================

    private static void scenario_01_render() throws Exception {
        log.info("=== Scenario 01: Render ===");

        int width = DEFAULT_WIDTH;
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        try {
            DsmlStructDocument doc = createAndMeasureDocument(surface);

            if (resizeSurfaceToDocument(surface, doc, width) == null) {
                return;
            }

            surface.beginPaint();
            surface.fillBackground(GDI32.RGB(255, 255, 255));
            doc.render();

            savePng(surface, "scenario_01_render.png");
        } finally {
            surface.dispose();
        }

        log.info("Scenario 01 complete.");
    }

    private static void scenario_02_selection_single_char() throws Exception {
        log.info("=== Scenario 02: Selection (single char) ===");

        int width = DEFAULT_WIDTH;
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        try {
            DsmlStructDocument doc = createAndMeasureDocument(surface);

            if (resizeSurfaceToDocument(surface, doc, width) == null) {
                return;
            }

            // Get first SoftPar
            BlockWithOwnHeight firstBlock = doc.getChildren().get(0);
            if (!(firstBlock instanceof SoftPar firstSoftPar)) {
                log.error("First block is not a SoftPar: {}", firstBlock.getClass().getSimpleName());
                return;
            }

            // Get target CharBox (index 4 = 'Y' in "May You...")
            int charIndex = 4;
            TextRun.CharBox charBox = firstSoftPar.getCharBoxAt(charIndex);
            if (charBox == null) {
                log.error("CharBox at index {} not found", charIndex);
                return;
            }

            log.info("Target char: '{}' at index {}", charBox.getCh(), charIndex);
            log.info("CharBox position: docX={}, docY={}, width={}",
                    charBox.getDocX(), charBox.getDocY(), charBox.getWidth());

            // Simulate mouse click at start of character
            int clickX = charBox.getDocX();
            int clickY = charBox.getDocY() + 8;  // approximate middle of line
            doc.onClickAt(clickX, clickY);
            log.trace("Click at ({}, {})", clickX, clickY);

            // Simulate mouse drag to end of character (selects it)
            int dragX = clickX + charBox.getWidth();
            int dragY = clickY;
            doc.onDragTo(dragX, dragY);
            log.trace("Drag to ({}, {})", dragX, dragY);

            // Render with selection highlighted
            surface.beginPaint();
            surface.fillBackground(GDI32.RGB(255, 255, 255));
            doc.render();

            savePng(surface, "scenario_02_selection.png");
        } finally {
            surface.dispose();
        }

        log.info("Scenario 02 complete.");
    }

    private static void scenario_03_selection_cross_softpar() throws Exception {
        log.info("=== Scenario 03: Selection (cross SoftPar) ===");

        int width = DEFAULT_WIDTH;
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        try {
            DsmlStructDocument doc = createAndMeasureDocument(surface);

            if (resizeSurfaceToDocument(surface, doc, width) == null) {
                return;
            }

            // Get first and second SoftPar
            var children = doc.getChildren();
            if (children.size() < 2) {
                log.error("Need at least 2 SoftPars, found {}", children.size());
                return;
            }

            BlockWithOwnHeight firstBlock = children.get(0);
            BlockWithOwnHeight secondBlock = children.get(1);

            if (!(firstBlock instanceof SoftPar firstSoftPar)) {
                log.error("First block is not a SoftPar: {}", firstBlock.getClass().getSimpleName());
                return;
            }
            if (!(secondBlock instanceof SoftPar secondSoftPar)) {
                log.error("Second block is not a SoftPar: {}", secondBlock.getClass().getSimpleName());
                return;
            }

            // Start: char at index 10 in first SoftPar
            int startIndex = 10;
            TextRun.CharBox startBox = firstSoftPar.getCharBoxAt(startIndex);
            if (startBox == null) {
                log.error("Start CharBox at index {} not found", startIndex);
                return;
            }

            // End: char at index 5 in second SoftPar
            int endIndex = 5;
            TextRun.CharBox endBox = secondSoftPar.getCharBoxAt(endIndex);
            if (endBox == null) {
                log.error("End CharBox at index {} not found", endIndex);
                return;
            }

            log.info("Start: '{}' at index {} in SoftPar 1", startBox.getCh(), startIndex);
            log.info("End: '{}' at index {} in SoftPar 2", endBox.getCh(), endIndex);

            // Simulate mouse click at start
            int clickX = startBox.getDocX();
            int clickY = startBox.getDocY() + 8;
            doc.onClickAt(clickX, clickY);

            // Simulate mouse drag to end
            int dragX = endBox.getDocX() + endBox.getWidth();
            int dragY = endBox.getDocY() + 8;
            doc.onDragTo(dragX, dragY);

            // Render with selection highlighted
            surface.beginPaint();
            surface.fillBackground(GDI32.RGB(255, 255, 255));
            doc.render();

            savePng(surface, "scenario_03_cross_selection.png");
        } finally {
            surface.dispose();
        }

        log.info("Scenario 03 complete.");
    }
}
