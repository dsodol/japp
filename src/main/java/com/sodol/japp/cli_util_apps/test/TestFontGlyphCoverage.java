package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.GDI32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Proves, via GDI, whether a given font actually contains a glyph for specific
 * code points. Uses GetGlyphIndicesW with GGI_MARK_NONEXISTING_GLYPHS: any code
 * point the font lacks comes back as glyph index 0xFFFF (notdef).
 *
 * Checks JetBrains Mono (the app's configured monospaced font) for:
 *   U+23F5 ⏵ black medium right-pointing triangle (Claude's auto/accept icon)
 *   U+23F8 ⏸ double vertical bar / pause (Claude's plan-mode icon)
 * plus a couple of controls/ASCII as sanity references.
 */
public class TestFontGlyphCoverage {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    private static final int GGI_MARK_NONEXISTING_GLYPHS = 0x0001;

    // DWORD GetGlyphIndicesW(HDC hdc, LPCWSTR lpstr, int c, LPWORD pgi, DWORD fl)
    private static final MethodHandle getGlyphIndicesW;
    static {
        SymbolLookup gdi = SymbolLookup.libraryLookup("gdi32", Arena.global());
        getGlyphIndicesW = Linker.nativeLinker().downcallHandle(
                gdi.find("GetGlyphIndicesW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,    // returns count (or GDI_ERROR)
                        ValueLayout.ADDRESS,     // hdc
                        ValueLayout.ADDRESS,     // lpstr (wchar)
                        ValueLayout.JAVA_INT,    // count
                        ValueLayout.ADDRESS,     // pgi (WORD*)
                        ValueLayout.JAVA_INT));  // flags
    }

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, TestFontGlyphCoverage.class, Level.INFO);

        // Hardcoded faces (MCP arg splitting would break multi-word names).
        probeFont("JetBrains Mono");
        probeFont("Segoe UI Symbol");
    }

    private static void probeFont(String fontName) {
        log.info("=== Glyph coverage for font: '{}' ===", fontName);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment hfont = GDI32.CreateFontW(-16, fontName, GDI32.FW_NORMAL, false, arena);
            MemorySegment hdc = GDI32.CreateCompatibleDC();
            MemorySegment prev = GDI32.SelectObject(hdc, hfont);

            checkGlyph(hdc, arena, 0x23F5, "U+23F5 ⏵ right triangle (auto/accept icon)");
            checkGlyph(hdc, arena, 0x23F8, "U+23F8 ⏸ pause bars (plan-mode icon)");
            checkGlyph(hdc, arena, 0x2192, "U+2192 → rightwards arrow");
            checkGlyph(hdc, arena, 'A',    "U+0041 'A' (sanity: must exist)");

            // Advance widths at -16px height — reveals how much symbol glyphs
            // overflow a monospace cell (cell width ≈ width of 'M').
            width(hdc, arena, 'M', "'M' (cell-width reference)");
            width(hdc, arena, '⏸', "⏸ U+23F8");
            width(hdc, arena, '⏵', "⏵ U+23F5");

            GDI32.SelectObject(hdc, prev);
            GDI32.DeleteDC(hdc);
            GDI32.DeleteObject(hfont);
        }

        log.info("=== done ===");
    }

    private static void width(MemorySegment hdc, Arena arena, char ch, String label) {
        MemorySegment buf = arena.allocate(ValueLayout.JAVA_CHAR);
        buf.set(ValueLayout.JAVA_CHAR, 0, ch);
        GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdc, buf, 1, arena);
        log.info("  width {} -> {} px", label, ext != null ? ext.cx() : -1);
    }

    private static void checkGlyph(MemorySegment hdc, Arena arena, int codePoint, String label) {
        MemorySegment str = arena.allocate(ValueLayout.JAVA_CHAR);
        str.set(ValueLayout.JAVA_CHAR, 0, (char) codePoint);
        MemorySegment out = arena.allocate(ValueLayout.JAVA_SHORT);

        int result;
        try {
            result = (int) getGlyphIndicesW.invokeExact(hdc, str, 1, out, GGI_MARK_NONEXISTING_GLYPHS);
        } catch (Throwable t) {
            throw new RuntimeException("GetGlyphIndicesW failed", t);
        }

        int glyph = out.get(ValueLayout.JAVA_SHORT, 0) & 0xFFFF;
        boolean present = glyph != 0xFFFF;
        log.info("  {}  -> glyphIndex={} ({}){}",
                label, glyph,
                present ? "PRESENT" : "MISSING (notdef)",
                result == -1 ? "  [GDI_ERROR]" : "");
    }
}
