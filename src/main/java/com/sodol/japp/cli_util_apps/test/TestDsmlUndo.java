package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.struct.DsmlStructDocument;
import com.sodol.japp.ui.GdiOffscreenDrawingSurface;
import org.eclipse.swt.widgets.Event;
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
 * Headless test for Document undo functionality.
 * Scenarios:
 * 1. Type one character, undo
 * 2. Type several characters, undo all
 */
public class TestDsmlUndo {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final int DEFAULT_WIDTH = 800;

    private static Path runOutputDir;

    public static void main(String[] args) throws Exception {
        initRun();

        scenario_01_type_one_char_undo();
        scenario_02_type_several_chars_undo_all();

        log.info("All scenarios complete. Output: {}", runOutputDir);
    }

    // ============================================================
    // INFRASTRUCTURE
    // ============================================================

    private static void initRun() throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.INFO);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
        runOutputDir = WORKING_DIR.resolve("test_reports")
                .resolve("TestDsmlUndo")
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

    private static void renderDocument(GdiOffscreenDrawingSurface surface, DsmlStructDocument doc) {
        surface.beginPaint();
        surface.fillBackground(GDI32.RGB(255, 255, 255));
        doc.render();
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

    /**
     * Simulate typing a character via key event.
     */
    private static void typeChar(DsmlStructDocument doc, char ch) {
        Event event = new Event();
        event.character = ch;
        event.keyCode = ch;
        doc.handleKeyEvent(event);
        doc.calcDimensions();
    }

    /**
     * Simulate Ctrl+Z undo via key event pattern from DsmlEditorBase.
     */
    private static boolean performUndo(DsmlStructDocument doc) {
        if (doc.canUndo()) {
            doc.undo();
            doc.calcDimensions();
            return true;
        }
        return false;
    }

    /**
     * Get plain text from first SoftPar for verification.
     */
    private static String getFirstSoftParText(DsmlStructDocument doc) {
        StringBuilder sb = new StringBuilder();
        if (!doc.getChildren().isEmpty()) {
            doc.getChildren().get(0).getPlainText(sb);
        }
        return sb.toString();
    }

    // ============================================================
    // SCENARIOS
    // ============================================================

    private static void scenario_01_type_one_char_undo() throws Exception {
        log.info("=== Scenario 01: Type one char, undo ===");

        int width = DEFAULT_WIDTH;
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        try {
            DsmlStructDocument doc = createAndMeasureDocument(surface);

            if (resizeSurfaceToDocument(surface, doc, width) == null) {
                return;
            }

            // Focus document to place caret
            doc.onFocusReceived();
            doc.calcDimensions();

            // Capture initial text
            String initialText = getFirstSoftParText(doc);
            log.info("Initial text: '{}'", initialText);

            // Screenshot: initial state
            renderDocument(surface, doc);
            savePng(surface, "scenario_01_initial.png");

            // Type one character 'X'
            log.info("Typing 'X'...");
            typeChar(doc, 'X');

            // Resize surface if needed after content change
            resizeSurfaceToDocument(surface, doc, width);

            String afterTypeText = getFirstSoftParText(doc);
            log.info("After typing: '{}'", afterTypeText);

            // Screenshot: after typing
            renderDocument(surface, doc);
            savePng(surface, "scenario_01_after_type.png");

            // Undo with Ctrl+Z pattern
            log.info("Performing undo (Ctrl+Z)...");
            boolean undone = performUndo(doc);
            log.info("Undo performed: {}", undone);

            // Resize surface if needed after undo
            resizeSurfaceToDocument(surface, doc, width);

            String afterUndoText = getFirstSoftParText(doc);
            log.info("After undo: '{}'", afterUndoText);

            // Screenshot: after undo
            renderDocument(surface, doc);
            savePng(surface, "scenario_01_after_undo.png");

            // Verify
            if (afterUndoText.equals(initialText)) {
                log.info("PASS: Text restored to initial state");
            } else {
                log.error("FAIL: Text mismatch. Expected '{}', got '{}'", initialText, afterUndoText);
            }

        } finally {
            surface.dispose();
        }

        log.info("Scenario 01 complete.");
    }

    private static void scenario_02_type_several_chars_undo_all() throws Exception {
        log.info("=== Scenario 02: Type several chars, undo all ===");

        int width = DEFAULT_WIDTH;
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        try {
            DsmlStructDocument doc = createAndMeasureDocument(surface);

            if (resizeSurfaceToDocument(surface, doc, width) == null) {
                return;
            }

            // Focus document to place caret
            doc.onFocusReceived();
            doc.calcDimensions();

            // Capture initial text
            String initialText = getFirstSoftParText(doc);
            log.info("Initial text: '{}'", initialText);

            // Screenshot: initial state
            renderDocument(surface, doc);
            savePng(surface, "scenario_02_initial.png");

            // Type multiple characters
            char[] chars = {'A', 'B', 'C', 'D', 'E'};
            for (int i = 0; i < chars.length; i++) {
                char ch = chars[i];
                log.info("Typing '{}'...", ch);
                typeChar(doc, ch);

                resizeSurfaceToDocument(surface, doc, width);

                String currentText = getFirstSoftParText(doc);
                log.info("After typing '{}': '{}'", ch, currentText);

                // Screenshot after each character
                renderDocument(surface, doc);
                savePng(surface, String.format("scenario_02_after_char_%d_%c.png", i + 1, ch));
            }

            // Undo all
            int undoCount = 0;
            while (doc.canUndo()) {
                undoCount++;
                log.info("Performing undo #{} (Ctrl+Z)...", undoCount);
                performUndo(doc);

                resizeSurfaceToDocument(surface, doc, width);

                String currentText = getFirstSoftParText(doc);
                log.info("After undo #{}: '{}'", undoCount, currentText);

                // Screenshot after each undo
                renderDocument(surface, doc);
                savePng(surface, String.format("scenario_02_undo_%d.png", undoCount));
            }

            log.info("Total undos performed: {}", undoCount);

            // Final state
            String finalText = getFirstSoftParText(doc);
            log.info("Final text: '{}'", finalText);

            // Screenshot: final state
            renderDocument(surface, doc);
            savePng(surface, "scenario_02_final.png");

            // Verify
            if (finalText.equals(initialText)) {
                log.info("PASS: Text restored to initial state after {} undos", undoCount);
            } else {
                log.error("FAIL: Text mismatch. Expected '{}', got '{}'", initialText, finalText);
            }

        } finally {
            surface.dispose();
        }

        log.info("Scenario 02 complete.");
    }
}
