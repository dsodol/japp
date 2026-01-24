package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.ArrayList;
import java.util.List;

/**
 * Computes final positions for wrapped lines.
 * Converts List of MeasuredChar lists to List of Line objects with absolute positions.
 */
public class LayoutEngine {

    /** Margin from left edge */
    private final int marginLeft;

    /** Margin from top edge */
    private final int marginTop;

    public LayoutEngine(int marginLeft, int marginTop) {
        this.marginLeft = marginLeft;
        this.marginTop = marginTop;
    }

    /**
     * Default layout settings.
     */
    public LayoutEngine() {
        this(20, 20);
    }

    /**
     * Layout wrapped lines into positioned Line objects.
     *
     * @param wrappedLines Lines from WordWrapper (one block's worth)
     * @param startY       Y position to start layout from
     * @return List of positioned Lines
     */
    public List<Line> layoutLines(List<List<MeasuredChar>> wrappedLines, int startY) {
        List<Line> result = new ArrayList<>();
        int y = startY;

        for (List<MeasuredChar> charList : wrappedLines) {
            if (charList.isEmpty()) {
                // Empty line - use a default height and spacing
                result.add(new Line(y, 16, 13, 3, new ArrayList<>()));
                y += 16 + 3;
                continue;
            }

            // Compute line metrics
            int maxAscent = 0;
            int maxDescent = 0;
            int maxExternalLeading = 0;
            for (MeasuredChar mc : charList) {
                if (mc.ascent > maxAscent) maxAscent = mc.ascent;
                if (mc.descent > maxDescent) maxDescent = mc.descent;
                if (mc.externalLeading > maxExternalLeading) maxExternalLeading = mc.externalLeading;
            }
            int height = maxAscent + maxDescent;

            // Calculate line spacing: use externalLeading or 20% of height as fallback
            int spacingAfter = Math.max(maxExternalLeading, height / 5);

            // Compute X positions
            List<Char> chars = new ArrayList<>(charList.size());
            int x = marginLeft;
            for (MeasuredChar mc : charList) {
                chars.add(Char.fromMeasured(mc, x));
                x += mc.width;
            }

            result.add(new Line(y, height, maxAscent, spacingAfter, chars));
            y += height + spacingAfter;
        }

        return result;
    }

    /**
     * Layout an entire document.
     *
     * @param document      Parsed document
     * @param measurer      Text measurer for converting runs to MeasuredChar
     * @param wrapper       Word wrapper
     * @param viewportWidth Available width for text
     * @return List of all lines in the document
     */
    public List<Line> layoutDocument(Document document, TextMeasurer measurer,
                                      WordWrapper wrapper, int viewportWidth) {
        List<Line> allLines = new ArrayList<>();
        int y = marginTop;

        for (Block block : document.blocks) {
            // Measure block
            List<MeasuredChar> measured = measurer.measureBlock(block);

            // Wrap
            int effectiveWidth = viewportWidth - marginLeft * 2;
            List<List<MeasuredChar>> wrapped = wrapper.wrap(measured, effectiveWidth);

            // Layout
            List<Line> blockLines = layoutLines(wrapped, y);
            allLines.addAll(blockLines);

            // Next block starts after last line + its spacing
            if (!blockLines.isEmpty()) {
                Line lastLine = blockLines.get(blockLines.size() - 1);
                y = lastLine.y + lastLine.height + lastLine.spacingAfter;
            }
        }

        return allLines;
    }

    /**
     * Get total document height after layout.
     */
    public int getDocumentHeight(List<Line> lines) {
        if (lines.isEmpty()) {
            return marginTop * 2;
        }
        Line last = lines.get(lines.size() - 1);
        return last.y + last.height + last.spacingAfter + marginTop;
    }
}
