package com.sodol.japp.ui.d2d;

import com.sodol.infra.windows.DWrite;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;

/**
 * DirectWrite-based font reference implementing IFontRef.
 *
 * <p>Holds an IDWriteTextFormat pointer and caches font metrics.
 * Metrics are computed once at construction by creating a single-character
 * text layout and querying its line metrics.</p>
 *
 * <p>All methods are protected by try-catch to prevent crashes.</p>
 */
public class D2D_FontRef implements IFontRef {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final LogicalFontData logicalFontData;
    private final MemorySegment pTextFormat;  // IDWriteTextFormat*
    private final MemorySegment pFactory;     // IDWriteFactory* (for creating layouts)

    // Cached metrics (computed once at construction, all in pixels)
    private final int ascent;
    private final int descent;
    private final int lineGap;
    private final int characterBodyHeight;
    private final int cellHeight;
    private final float fontSize;

    // Pre-allocated measurement resources
    private final Arena measurementArena;
    private final MemorySegment twoCharBuffer;
    private final MemorySegment ppTextLayout;

    /**
     * Creates a D2D font reference.
     *
     * @param pFactory        IDWriteFactory pointer (retained, not owned)
     * @param pTextFormat     IDWriteTextFormat pointer (owned, will be released on dispose)
     * @param logicalFontData the logical font specification
     * @param arena           arena for temporary allocations during metric computation
     */
    public D2D_FontRef(MemorySegment pFactory, MemorySegment pTextFormat,
                       LogicalFontData logicalFontData, Arena arena) {
        this.pFactory = pFactory;
        this.pTextFormat = pTextFormat;
        this.logicalFontData = logicalFontData;

        // Get font size safely
        float fs;
        try {
            fs = DWrite.getFontSize(pTextFormat);
        } catch (Exception e) {
            log.warn("Failed to get font size, using default", e);
            fs = logicalFontData.getSize();
        }
        this.fontSize = fs;

        // Compute metrics by creating a text layout with a sample character
        int a, d, lg, cbh, ch;
        try {
            MemorySegment layout = DWrite.createTextLayout(pFactory, "Hg", pTextFormat, 1000f, 1000f, arena);
            if (layout != null && !layout.equals(MemorySegment.NULL)) {
                try {
                    MemorySegment lineMetrics = DWrite.getLineMetrics(layout, arena);
                    if (lineMetrics != null && !lineMetrics.equals(MemorySegment.NULL)) {
                        float lineHeight = DWrite.getLineHeight(lineMetrics);
                        float baseline = DWrite.getLineBaseline(lineMetrics);

                        ch = Math.round(lineHeight);  // Cell height (full line slot)
                        a = Math.round(baseline);     // Ascent (includes internal leading)
                        d = Math.round(lineHeight - baseline);  // Descent

                        // Character body height is the em height (fontSize in DIPs)
                        cbh = Math.round(fontSize);

                        // LineGap is internal leading: difference between cell height and character body
                        lg = ch - cbh;
                        if (lg < 0) lg = 0;
                    } else {
                        // Fallback estimates
                        cbh = Math.round(fontSize);
                        lg = Math.round(fontSize * 0.2f);
                        ch = cbh + lg;
                        a = Math.round(fontSize * 0.8f) + lg;
                        d = Math.round(fontSize * 0.2f);
                    }
                } finally {
                    DWrite.release(layout);
                }
            } else {
                // Fallback estimates
                cbh = Math.round(fontSize);
                lg = Math.round(fontSize * 0.2f);
                ch = cbh + lg;
                a = Math.round(fontSize * 0.8f) + lg;
                d = Math.round(fontSize * 0.2f);
            }
        } catch (Exception e) {
            log.warn("Failed to compute font metrics, using estimates", e);
            cbh = Math.round(fontSize);
            lg = Math.round(fontSize * 0.2f);
            ch = cbh + lg;
            a = Math.round(fontSize * 0.8f) + lg;
            d = Math.round(fontSize * 0.2f);
        }

        this.ascent = a;
        this.descent = d;
        this.lineGap = lg;
        this.characterBodyHeight = cbh;
        this.cellHeight = ch;

        // Initialize measurement resources
        this.measurementArena = Arena.ofAuto();
        this.twoCharBuffer = measurementArena.allocate(ValueLayout.JAVA_CHAR, 2);
        this.ppTextLayout = measurementArena.allocate(ValueLayout.ADDRESS);
    }

    /**
     * Gets the native IDWriteTextFormat pointer.
     */
    public MemorySegment getTextFormat() {
        return pTextFormat;
    }

    /**
     * Gets the IDWriteFactory pointer (for creating text layouts).
     */
    public MemorySegment getFactory() {
        return pFactory;
    }

    @Override
    public String getName() {
        return logicalFontData.getName();
    }

    @Override
    public int getAscent() {
        return ascent;
    }

    @Override
    public int getDescent() {
        return descent;
    }

    @Override
    public int getLineGap() {
        return lineGap;
    }

    @Override
    public int getCharacterBodyHeight() {
        return characterBodyHeight;
    }

    @Override
    public int getCellHeight() {
        return cellHeight;
    }

    @Override
    public int[] getCharacterPositions(String text) {
        if (text == null || text.isEmpty()) {
            return new int[0];
        }

        // Fallback positions based on average character width
        int[] fallbackPositions = new int[text.length()];
        int avgWidth = Math.round(fontSize * 0.6f);
        for (int i = 0; i < text.length(); i++) {
            fallbackPositions[i] = i * avgWidth;
        }

        try (Arena arena = Arena.ofConfined()) {
            // Create text layout for the string
            MemorySegment layout = DWrite.createTextLayout(pFactory, text, pTextFormat, 100000f, 1000f, arena);
            if (layout == null || layout.equals(MemorySegment.NULL)) {
                return fallbackPositions;
            }

            try {
                // Get cluster count
                int clusterCount;
                try {
                    clusterCount = DWrite.getClusterCount(layout, arena);
                } catch (Exception e) {
                    log.trace("getClusterCount failed, using text length", e);
                    clusterCount = text.length();
                }

                if (clusterCount <= 0) {
                    clusterCount = text.length();
                }

                // Get cluster metrics
                MemorySegment clusters;
                try {
                    clusters = DWrite.getClusterMetrics(layout, clusterCount, arena);
                } catch (Exception e) {
                    log.trace("getClusterMetrics failed", e);
                    return fallbackPositions;
                }

                if (clusters == null || clusters.equals(MemorySegment.NULL)) {
                    return fallbackPositions;
                }

                // Build character positions from cluster widths
                int[] positions = new int[text.length()];
                float x = 0;
                int charIndex = 0;

                for (int i = 0; i < clusterCount && charIndex < text.length(); i++) {
                    float clusterWidth = DWrite.getClusterWidth(clusters, i);
                    int clusterLength = DWrite.getClusterLength(clusters, i);

                    // Each character in the cluster gets the same starting position
                    for (int j = 0; j < clusterLength && charIndex < text.length(); j++) {
                        positions[charIndex] = Math.round(x);
                        charIndex++;
                    }
                    x += clusterWidth;
                }

                // Fill any remaining positions
                while (charIndex < text.length()) {
                    positions[charIndex] = Math.round(x);
                    charIndex++;
                }

                return positions;
            } finally {
                DWrite.release(layout);
            }
        } catch (Exception e) {
            log.warn("getCharacterPositions failed, returning fallback", e);
            return fallbackPositions;
        }
    }

    @Override
    public int getCharPairWidth(char first, char second) {
        twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 0, first);
        twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 1, second);

        MemorySegment layout = DWrite.createTextLayout(pFactory, twoCharBuffer, 2,
                pTextFormat, 100000f, 1000f, ppTextLayout);

        if (layout == null || layout.equals(MemorySegment.NULL)) {
            return Math.round(fontSize * 0.6f);
        }

        try {
            // Get cluster metrics for first character width
            MemorySegment clusters = DWrite.getClusterMetrics(layout, 2, measurementArena);
            if (clusters != null && !clusters.equals(MemorySegment.NULL)) {
                return Math.round(DWrite.getClusterWidth(clusters, 0));
            }
            return Math.round(fontSize * 0.6f);
        } finally {
            DWrite.release(layout);
        }
    }

    @Override
    public boolean isBold() {
        return logicalFontData.isBold();
    }

    @Override
    public boolean isItalic() {
        return logicalFontData.isItalic();
    }

    /**
     * Releases the IDWriteTextFormat COM object.
     */
    public void dispose() {
        try {
            if (pTextFormat != null && !pTextFormat.equals(MemorySegment.NULL)) {
                DWrite.release(pTextFormat);
            }
        } catch (Exception e) {
            log.warn("Error disposing D2D_FontRef", e);
        }
    }

    @Override
    public int getTextWidth(String s) {
        return 0;
    }

    @Override
    public LogicalFontData getTargetLogicalFontData() {
        return null;
    }
}
