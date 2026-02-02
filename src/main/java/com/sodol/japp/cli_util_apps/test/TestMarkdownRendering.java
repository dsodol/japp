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
import java.util.List;

/**
 * Headless markdown rendering test.
 *
 * <p>Parses a markdown file, renders it to a GDI offscreen bitmap,
 * and saves the result as a PNG image for visual verification.</p>
 *
 * <p>Uses a two-pass approach: first pass at minimal height to measure
 * the document, then resizes the surface to the exact document height
 * and renders.</p>
 */
public class TestMarkdownRendering {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    private static final int DEFAULT_WIDTH = 2000;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.INFO);

        // Resolve input and output paths
        Path inputPath = WORKING_DIR.resolve("docs/md_doc_ref.md");
        Path outputDir = WORKING_DIR.resolve("test_reports");
        Files.createDirectories(outputDir);

        int width = DEFAULT_WIDTH;
        if (args.length > 0) {
            width = Integer.parseInt(args[0]);
            log.info("Using custom width: {}", width);
        }

        log.info("Input:  {}", inputPath);
        log.info("Output: {}", outputDir);
        log.info("Width:  {}", width);

        // Read markdown (first N lines, or all if not specified)
        List<String> allLines = Files.readAllLines(inputPath);
        int maxLines = 0;
        if (args.length > 1) {
            maxLines = Integer.parseInt(args[1]);
        }
        if (maxLines > 0 && maxLines < allLines.size()) {
            allLines = allLines.subList(0, maxLines);
            log.info("Truncated to first {} lines", maxLines);
        }
        String markdown = String.join("\n", allLines);
        log.trace("Markdown content ({} chars):\n{}", markdown.length(), markdown);
        log.info("Loaded markdown: {} lines, {} chars", allLines.size(), markdown.length());

        // Pass 1: create surface at minimal height, parse and measure
        log.info("Pass 1: measuring document height...");
        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(width, 1);

        Document doc = new Document(surface);
        doc.parseMarkdown(markdown);
        doc.setShowBorder(false);
        doc.calcDimensions();

        int docHeight = doc.getOuterArea().getHeight();
        log.info("Document height: {} px", docHeight);

        if (docHeight <= 0) {
            log.error("Document height is {} — nothing to render", docHeight);
            surface.dispose();
            return;
        }

        // Pass 2: resize to exact document height, recalculate and render
        log.info("Pass 2: resizing surface to {}x{} and rendering...", width, docHeight);
        surface.resize(width, docHeight);

        doc.calcDimensions();

        surface.beginPaint();
        surface.fillBackground(GDI32.RGB(255, 255, 255));
        doc.render();

        // Extract pixels and save as PNG chunks (max 2000px height each)
        // GDI BGRA on little-endian x86: reading 4 bytes as int = 0x00RRGGBB = TYPE_INT_RGB
        int[] pixels = surface.getPixels().toArray(ValueLayout.JAVA_INT);

        int maxChunkHeight = 2000;
        int totalChunks = (docHeight + maxChunkHeight - 1) / maxChunkHeight;
        log.info("Saving {} image chunks (max {}px each)...", totalChunks, maxChunkHeight);

        for (int chunk = 0; chunk < totalChunks; chunk++) {
            int startY = chunk * maxChunkHeight;
            int chunkHeight = Math.min(maxChunkHeight, docHeight - startY);

            BufferedImage image = new BufferedImage(width, chunkHeight, BufferedImage.TYPE_INT_RGB);
            image.setRGB(0, 0, width, chunkHeight, pixels, startY * width, width);

            String filename = String.format("md_render_test_%03d.png", chunk + 1);
            Path chunkPath = outputDir.resolve(filename);
            ImageIO.write(image, "PNG", chunkPath.toFile());
            log.info("  {} ({} bytes, y={}..{})", filename, Files.size(chunkPath), startY, startY + chunkHeight);
        }

        // Performance stats
        Document.DocumentPerfStats stats = doc.getPerfStats();
        log.info("Performance: calcMinWidth avg {}ms ({}x), doCalcDimensions avg {}ms ({}x), render avg {}ms ({}x)",
                String.format("%.2f", stats.calcMinWidthAvgMs()), stats.calcMinWidthCount(),
                String.format("%.2f", stats.doCalcDimensionsAvgMs()), stats.doCalcDimensionsCount(),
                String.format("%.2f", stats.renderAvgMs()), stats.renderCount());

        surface.dispose();
        log.info("Done.");
    }
}
