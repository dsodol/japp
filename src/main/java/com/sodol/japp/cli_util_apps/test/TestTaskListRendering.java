package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.Document;
import com.sodol.japp.ui.GdiOffscreenDrawingSurface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Renders a task list to PNG for visual verification.
 *
 * <p>Verifies that task list items use checkbox prefixes (☑/☐)
 * instead of bullet points, with no double-prefix issue.</p>
 */
public class TestTaskListRendering {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    private static final int WIDTH = 800;

    private static final String MARKDOWN = """
            # Task List Test
            
            ## Basic task list
            
            - [x] Completed task
            - [ ] Pending task
            - [x] Another done item
            
            ## Mixed list (regular + task items)
            
            - Regular bullet item
            - [x] Task item mixed in
            - Another regular item
            - [ ] Another task item
            
            ## Nested task list
            
            - [x] Parent task done
                - [x] Child task done
                - [ ] Child task pending
            - [ ] Parent task pending
                - [ ] All children pending
                - [ ] This one too
            
            ## Task list with formatting
            
            - [x] Task with **bold** text
            - [ ] Task with *italic* text
            - [x] Task with `inline code`
            """;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.INFO);

        Path outputDir = WORKING_DIR.resolve("test_reports");
        Files.createDirectories(outputDir);

        log.info("Rendering task list test (width={})", WIDTH);

        // Pass 1: measure
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(WIDTH, 1);
        Document doc = new Document(surface);
        doc.parseMarkdown(MARKDOWN);
        doc.setShowBorder(false);
        doc.calcDimensions();

        int docHeight = doc.getOuterArea().getHeight();
        log.info("Document height: {} px", docHeight);

        // Pass 2: render
        surface.resize(WIDTH, docHeight);
        doc.calcDimensions();

        surface.beginPaint();
        surface.fillBackground(GDI32.RGB(255, 255, 255));
        doc.render();

        // Save single PNG
        int[] pixels = surface.getPixels().toArray(ValueLayout.JAVA_INT);
        BufferedImage image = new BufferedImage(WIDTH, docHeight, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, WIDTH, docHeight, pixels, 0, WIDTH);

        Path outputPath = outputDir.resolve("task_list_test.png");
        ImageIO.write(image, "PNG", outputPath.toFile());
        log.info("Saved: {} ({} bytes)", outputPath, Files.size(outputPath));

        surface.dispose();
        log.info("Done.");
    }
}
