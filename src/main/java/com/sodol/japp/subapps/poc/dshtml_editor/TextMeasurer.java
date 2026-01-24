package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;

import java.util.*;

/**
 * Measures text runs and produces MeasuredChar lists.
 * Uses DS_Canvas for font registration and GDI32 for character measurements.
 */
public class TextMeasurer {

    private final DS_Canvas canvas;

    // Cache: FontKey -> FontRef
    private final Map<FontKey, DS_Canvas.FontRef> fontCache = new HashMap<>();

    // Cache: FontRef -> TextMetrics (ascent/descent)
    private final Map<DS_Canvas.FontRef, GDI32.TextMetrics> metricsCache = new HashMap<>();

    public TextMeasurer(DS_Canvas canvas) {
        this.canvas = canvas;
    }

    /**
     * Measure a block and return a flat list of MeasuredChar.
     */
    public List<MeasuredChar> measureBlock(Block block) {
        List<MeasuredChar> result = new ArrayList<>();

        for (TextRun run : block.runs) {
            List<MeasuredChar> runChars = measureRun(run);
            result.addAll(runChars);
        }

        return result;
    }

    /**
     * Measure a single text run.
     */
    private List<MeasuredChar> measureRun(TextRun run) {
        if (run.text.isEmpty()) {
            return Collections.emptyList();
        }

        // Get or create font for this run
        DS_Canvas.FontRef fontRef = getOrCreateFont(run.resolvedFont, run.bold, run.italic);

        // Get font metrics (ascent/descent/externalLeading)
        GDI32.TextMetrics metrics = getOrMeasureMetrics(fontRef);

        // Get character advance widths with kerning
        int[] widths = canvas.getCharacterPositions(run.text, fontRef);

        // Convert to MeasuredChar list
        List<MeasuredChar> result = new ArrayList<>(run.text.length());
        String text = run.text;

        for (int i = 0; i < text.length(); i++) {
            int width = (i < widths.length) ? widths[i] : 10;

            result.add(new MeasuredChar(
                    text.charAt(i),
                    width,
                    metrics.ascent(),
                    metrics.descent(),
                    metrics.externalLeading(),
                    fontRef,
                    run.bold,
                    run.italic
            ));
        }

        return result;
    }

    /**
     * Get or create a font for the given properties.
     */
    private DS_Canvas.FontRef getOrCreateFont(FontProps props, boolean bold, boolean italic) {
        FontKey key = new FontKey(props.family, props.size, bold, italic);

        DS_Canvas.FontRef cached = fontCache.get(key);
        if (cached != null) {
            return cached;
        }

        // Create SWT font style
        int style = SWT.NORMAL;
        if (bold) style |= SWT.BOLD;
        if (italic) style |= SWT.ITALIC;

        FontData fd = new FontData(props.family, props.size, style);
        DS_Canvas.FontRef ref = canvas.registerFont(fd);
        fontCache.put(key, ref);

        return ref;
    }

    /**
     * Get or measure font metrics for a font.
     */
    private GDI32.TextMetrics getOrMeasureMetrics(DS_Canvas.FontRef fontRef) {
        GDI32.TextMetrics cached = metricsCache.get(fontRef);
        if (cached != null) {
            return cached;
        }

        // Need to measure using GDI32
        GDI32.TextMetrics metrics = measureFontMetrics(fontRef);
        metricsCache.put(fontRef, metrics);
        return metrics;
    }

    /**
     * Measure font metrics using GDI32.GetTextMetricsW.
     */
    private GDI32.TextMetrics measureFontMetrics(DS_Canvas.FontRef fontRef) {
        return canvas.getTextMetrics(fontRef);
    }

    /**
     * Key for font caching.
     */
    private record FontKey(String family, int size, boolean bold, boolean italic) {}
}
