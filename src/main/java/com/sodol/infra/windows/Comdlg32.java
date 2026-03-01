package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

/**
 * FFM bindings to Windows comdlg32.dll.
 * Provides common file dialog (Open, Save).
 */
public final class Comdlg32 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup COMDLG32;

    // OPENFILENAMEW struct on x64:
    // lStructSize(4) + pad(4) + hwndOwner(8) + hInstance(8) + lpstrFilter(8) +
    // lpstrCustomFilter(8) + nMaxCustFilter(4) + nFilterIndex(4) + lpstrFile(8) +
    // nMaxFile(4) + pad(4) + lpstrFileTitle(8) + nMaxFileTitle(4) + pad(4) +
    // lpstrInitialDir(8) + lpstrTitle(8) + Flags(4) + nFileOffset(2) + nFileExtension(2) +
    // lpstrDefExt(8) + lCustData(8) + lpfnHook(8) + lpTemplateName(8) +
    // [V5 fields: pvReserved(8) + dwReserved(4) + FlagsEx(4)]
    // Total V4: 152 bytes, V5: 168 bytes. We use V4 (152).
    public static final int OPENFILENAMEW_SIZE = 152;

    // OPENFILENAMEW field offsets on x64
    private static final int OFN_LSTRUCTSIZE = 0;
    private static final int OFN_HWNDOWNER = 8;
    private static final int OFN_LPSTRFILTER = 24;
    private static final int OFN_LPSTRFILE = 48;
    private static final int OFN_NMAXFILE = 56;
    private static final int OFN_LPSTRTITLE = 80;
    private static final int OFN_FLAGS = 88;

    // OFN flags
    public static final int OFN_FILEMUSTEXIST = 0x00001000;
    public static final int OFN_PATHMUSTEXIST = 0x00000800;
    public static final int OFN_NOCHANGEDIR = 0x00000008;

    // CHOOSEFONTW struct on x64 (verified against commdlg.h:693)
    // lStructSize(4+4pad) + hwndOwner(8) + hDC(8) + lpLogFont(8) +
    // iPointSize(4) + Flags(4) + rgbColors(4+4pad) + lCustData(8) +
    // lpfnHook(8) + lpTemplateName(8) + hInstance(8) + lpszStyle(8) +
    // nFontType(2) + __alignment__(2) + nSizeMin(4) + nSizeMax(4+4pad)
    // Total: 104 bytes (8-aligned due to pointer members)
    public static final int CHOOSEFONTW_SIZE = 104;

    // CHOOSEFONTW field offsets on x64
    private static final int CF_LSTRUCTSIZE = 0;
    private static final int CF_HWNDOWNER = 8;
    private static final int CF_LPLOGFONT = 24;
    private static final int CF_IPOINTSIZE = 32;
    private static final int CF_FLAGS = 36;

    // CF flags
    public static final int CF_SCREENFONTS = 0x00000001;
    public static final int CF_INITTOLOGFONTSTRUCT = 0x00000040;
    public static final int CF_FORCEFONTEXIST = 0x00010000;

    private static final MethodHandle getOpenFileNameW;
    private static final MethodHandle chooseFontW;

    static {
        COMDLG32 = SymbolLookup.libraryLookup("comdlg32", Arena.global());

        // BOOL GetOpenFileNameW(LPOPENFILENAMEW lpofn)
        getOpenFileNameW = LINKER.downcallHandle(
                COMDLG32.find("GetOpenFileNameW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // lpofn
                )
        );

        // BOOL ChooseFontW(LPCHOOSEFONTW lpcf)
        chooseFontW = LINKER.downcallHandle(
                COMDLG32.find("ChooseFontW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // lpcf (CHOOSEFONTW*)
                )
        );
    }

    private Comdlg32() {}

    /**
     * Show an Open File dialog.
     *
     * @param hWndOwner  Owner window handle (0 for no owner)
     * @param title      Dialog title
     * @param filter     Filter string in Win32 format: "Description\0*.ext\0" pairs, double-null terminated.
     *                   Example: "JSON Files\0*.json\0All Files\0*.*\0"
     * @return Selected file path, or null if cancelled
     */
    public static String GetOpenFileName(long hWndOwner, String title, String filter) {
        try (Arena arena = Arena.ofConfined()) {
            // File buffer (MAX_PATH * 2 for Unicode + null)
            int maxFile = 260;
            MemorySegment fileBuf = arena.allocate((long) maxFile * 2);

            // Filter: each pair is "description\0pattern\0", ended by extra \0
            // The caller passes pairs separated by \0, we add final \0
            MemorySegment filterSeg = allocateFilterString(arena, filter);

            // Title
            MemorySegment titleSeg = allocateWideString(arena, title);

            // Allocate OPENFILENAMEW
            MemorySegment ofn = arena.allocate(OPENFILENAMEW_SIZE);
            ofn.set(ValueLayout.JAVA_INT, OFN_LSTRUCTSIZE, OPENFILENAMEW_SIZE);
            ofn.set(ValueLayout.JAVA_LONG, OFN_HWNDOWNER, hWndOwner);
            ofn.set(ValueLayout.ADDRESS, OFN_LPSTRFILTER, filterSeg);
            ofn.set(ValueLayout.ADDRESS, OFN_LPSTRFILE, fileBuf);
            ofn.set(ValueLayout.JAVA_INT, OFN_NMAXFILE, maxFile);
            ofn.set(ValueLayout.ADDRESS, OFN_LPSTRTITLE, titleSeg);
            ofn.set(ValueLayout.JAVA_INT, OFN_FLAGS, OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR);

            int result = (int) getOpenFileNameW.invokeExact(ofn);
            if (result == 0) {
                return null; // Cancelled
            }

            // Read the file path from the buffer
            return readWideString(fileBuf, maxFile);
        } catch (Throwable t) {
            throw new RuntimeException("GetOpenFileNameW failed", t);
        }
    }

    /**
     * Result from ChooseFont dialog.
     *
     * @param faceName  Selected font face name
     * @param lfHeight  LOGFONTW lfHeight (negative = character height)
     * @param weight    Font weight (400=normal, 700=bold)
     * @param italic    Whether italic was selected
     * @param pointSize Point size times 10 (e.g., 120 = 12pt)
     */
    public record FontChoice(String faceName, int lfHeight, int weight, boolean italic, int pointSize) {}

    /**
     * Show the Windows font chooser dialog.
     *
     * @param hWndOwner   Owner window handle
     * @param currentFont Current font handle (used to initialize the dialog)
     * @return FontChoice with the selected font, or null if cancelled
     */
    public static FontChoice ChooseFont(long hWndOwner, long currentFont) {
        try (Arena arena = Arena.ofConfined()) {
            // Allocate and fill LOGFONTW with current font properties
            MemorySegment logFont = arena.allocate(GDI32.LOGFONTW_SIZE);
            GDI32.GetLogFont(currentFont, logFont);

            // Allocate CHOOSEFONTW
            MemorySegment cf = arena.allocate(CHOOSEFONTW_SIZE);
            cf.set(ValueLayout.JAVA_INT, CF_LSTRUCTSIZE, CHOOSEFONTW_SIZE);
            cf.set(ValueLayout.JAVA_LONG, CF_HWNDOWNER, hWndOwner);
            cf.set(ValueLayout.ADDRESS, CF_LPLOGFONT, logFont);
            cf.set(ValueLayout.JAVA_INT, CF_FLAGS,
                    CF_SCREENFONTS | CF_INITTOLOGFONTSTRUCT | CF_FORCEFONTEXIST);

            int result = (int) chooseFontW.invokeExact(cf);
            if (result == 0) {
                return null; // Cancelled
            }

            // Read results from LOGFONTW
            String faceName = GDI32.ReadLogFontFaceName(logFont);
            int lfHeight = logFont.get(ValueLayout.JAVA_INT, GDI32.LF_HEIGHT);
            int weight = logFont.get(ValueLayout.JAVA_INT, GDI32.LF_WEIGHT);
            boolean italic = logFont.get(ValueLayout.JAVA_BYTE, GDI32.LF_ITALIC) != 0;
            int pointSize = cf.get(ValueLayout.JAVA_INT, CF_IPOINTSIZE);

            return new FontChoice(faceName, lfHeight, weight, italic, pointSize);
        } catch (Throwable t) {
            throw new RuntimeException("ChooseFontW failed", t);
        }
    }

    /**
     * Allocate a wide string (UTF-16LE, null-terminated).
     */
    private static MemorySegment allocateWideString(Arena arena, String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(bytes.length + 2); // +2 for null terminator
        seg.copyFrom(MemorySegment.ofArray(bytes));
        return seg;
    }

    /**
     * Allocate a filter string for OPENFILENAME.
     * Input: "Description\0*.ext\0Description2\0*.ext2\0"
     * Output: same but with extra \0 at the end (double null terminated).
     */
    private static MemorySegment allocateFilterString(Arena arena, String filter) {
        byte[] bytes = filter.getBytes(StandardCharsets.UTF_16LE);
        // Add extra double-null terminator (4 bytes: 2 for the char \0 we append + 2 existing)
        MemorySegment seg = arena.allocate(bytes.length + 4);
        seg.copyFrom(MemorySegment.ofArray(bytes));
        return seg;
    }

    /**
     * Read a null-terminated wide string from a memory segment.
     */
    private static String readWideString(MemorySegment seg, int maxChars) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < maxChars; i++) {
            char c = (char) seg.get(ValueLayout.JAVA_SHORT, (long) i * 2);
            if (c == 0) break;
            sb.append(c);
        }
        return sb.toString();
    }
}
