package com.sodol.japp.webview2;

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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Windows Spell Checking API (spellcheck.h) via FFM: one ISpellChecker for one BCP47 language.
 *
 * Used by the TinyMCE editor to put spelling suggestions into its context menu. Chromium
 * draws the red squiggles but never exposes suggestion text to the page or to the WebView2
 * host, so the suggestions come from the OS spell checker instead. It is the same engine
 * Edge uses on Windows, so the two agree nearly always.
 *
 * COM plumbing: an interface pointer is a pointer to a vtable (array of function pointers).
 * Each method is called by reading the function pointer at its slot index; the slot order
 * below is the declaration order in spellcheck.h (three IUnknown slots first).
 *
 * Threading: the factory is an in-proc STA object. Create and use an instance on one thread
 * only (the SWT UI thread, which SWT already initialises for COM).
 */
public class DS_WinSpellChecker {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int S_OK = 0;
    private static final int S_FALSE = 1;
    private static final int CLSCTX_INPROC_SERVER = 1;

    // GUID memory layout: Data1 LE, Data2 LE, Data3 LE, Data4 as-is.
    // CLSID_SpellCheckerFactory = {7AB36653-1796-484B-BDFA-E74F1DB7C1DC}
    private static final byte[] CLSID_SpellCheckerFactory = {
        0x53, 0x66, (byte) 0xB3, 0x7A, (byte) 0x96, 0x17, 0x4B, 0x48,
        (byte) 0xBD, (byte) 0xFA, (byte) 0xE7, 0x4F, 0x1D, (byte) 0xB7, (byte) 0xC1, (byte) 0xDC
    };
    // IID_ISpellCheckerFactory = {8E018A9D-2415-4677-BF08-794EA61F94BB}
    private static final byte[] IID_ISpellCheckerFactory = {
        (byte) 0x9D, (byte) 0x8A, 0x01, (byte) 0x8E, 0x15, 0x24, 0x77, 0x46,
        (byte) 0xBF, 0x08, 0x79, 0x4E, (byte) 0xA6, 0x1F, (byte) 0x94, (byte) 0xBB
    };

    // IUnknown slots
    private static final int SLOT_RELEASE = 2;
    // ISpellCheckerFactory slots
    private static final int SLOT_FACTORY_IS_SUPPORTED = 4;
    private static final int SLOT_FACTORY_CREATE_SPELL_CHECKER = 5;
    // ISpellChecker slots
    private static final int SLOT_CHECKER_CHECK = 4;
    private static final int SLOT_CHECKER_SUGGEST = 5;
    private static final int SLOT_CHECKER_ADD = 6;
    private static final int SLOT_CHECKER_IGNORE = 7;
    // IEnumString slots
    private static final int SLOT_ENUM_NEXT = 3;
    // IEnumSpellingError slots
    private static final int SLOT_ENUM_ERROR_NEXT = 3;
    // ISpellingError slots
    private static final int SLOT_ERROR_CORRECTIVE_ACTION = 5;
    private static final int SLOT_ERROR_REPLACEMENT = 6;

    private static final int CORRECTIVE_ACTION_REPLACE = 2;

    private static final Linker LINKER = Linker.nativeLinker();

    // HRESULT fn(this)
    private static final MethodHandle MH_THIS = LINKER.downcallHandle(
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    // HRESULT fn(this, ptr)
    private static final MethodHandle MH_THIS_PTR = LINKER.downcallHandle(
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    // HRESULT fn(this, ptr, ptr)
    private static final MethodHandle MH_THIS_PTR_PTR = LINKER.downcallHandle(
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    // HRESULT fn(this, ULONG, ptr, ptr)  -- IEnumString::Next
    private static final MethodHandle MH_THIS_INT_PTR_PTR = LINKER.downcallHandle(
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

    // ole32.dll entry points (the jextract WebView2 bindings do not link ole32).
    private static final SymbolLookup OLE32 = SymbolLookup.libraryLookup("ole32.dll", Arena.global());
    // HRESULT CoCreateInstance(REFCLSID, LPUNKNOWN, DWORD, REFIID, LPVOID*)
    private static final MethodHandle CO_CREATE_INSTANCE = LINKER.downcallHandle(OLE32.findOrThrow("CoCreateInstance"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    // void CoTaskMemFree(LPVOID)
    private static final MethodHandle CO_TASK_MEM_FREE = LINKER.downcallHandle(OLE32.findOrThrow("CoTaskMemFree"),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    // HRESULT CoInitializeEx(LPVOID, DWORD)
    private static final MethodHandle CO_INITIALIZE_EX = LINKER.downcallHandle(OLE32.findOrThrow("CoInitializeEx"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

    /**
     * CoInitializeEx(COINIT_APARTMENTTHREADED) for the calling thread. Not needed on the SWT
     * UI thread (SWT initialises COM there); for CLI checks and worker threads.
     */
    public static int coInitializeApartmentThreaded() {
        try {
            return (int) CO_INITIALIZE_EX.invokeExact(MemorySegment.NULL, 2);
        } catch (Throwable t) {
            throw new AssertionError("CoInitializeEx downcall failed", t);
        }
    }

    private final String languageTag;
    private MemorySegment checker;   // ISpellChecker*, null once disposed

    /**
     * Creates a spell checker for the given BCP47 tag (e.g. "en-US"). Fails fast with
     * IllegalStateException if the Windows spell checker is unavailable for that language.
     */
    public DS_WinSpellChecker(String languageTag) {
        this.languageTag = languageTag;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment factory = createFactory(arena);
            try {
                if (!isSupported(arena, factory, languageTag)) {
                    throw new IllegalStateException("Windows spell checker has no dictionary for " + languageTag);
                }
                MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
                int hr = call(factory, SLOT_FACTORY_CREATE_SPELL_CHECKER, MH_THIS_PTR_PTR, toWideString(arena, languageTag), out);
                if (hr != S_OK) {
                    throw new IllegalStateException("ISpellCheckerFactory::CreateSpellChecker failed: 0x" + Integer.toHexString(hr));
                }
                checker = out.get(ValueLayout.ADDRESS, 0);
                log.debug("Windows spell checker created for {} on thread {}", languageTag, Thread.currentThread().getName());
            } finally {
                release(factory);
            }
        }
    }

    /** Creates a checker for the default locale, falling back to en-US when that has no dictionary. */
    public static DS_WinSpellChecker forDefaultLocale() {
        String tag = Locale.getDefault().toLanguageTag();
        try {
            return new DS_WinSpellChecker(tag);
        } catch (IllegalStateException e) {
            if (tag.equals("en-US")) throw e;
            log.info("No Windows spell checker for {}, falling back to en-US", tag);
            return new DS_WinSpellChecker("en-US");
        }
    }

    public String getLanguageTag() {
        return languageTag;
    }

    /**
     * Spelling suggestions for one word. Returns null when the word is spelled correctly
     * (ISpellChecker::Check reports no error), otherwise the ISpellChecker::Suggest list,
     * with the checker's autocorrect replacement (if any) first. Empty list when the word
     * is misspelled but the checker has nothing to offer.
     *
     * Suggest alone cannot tell: despite the documentation it returns S_OK with candidates
     * for correctly spelled words too, hence the Check call.
     */
    public List<String> suggest(String word) {
        ensureAlive();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment wide = toWideString(arena, word);
            CheckResult check = check(arena, wide, word);
            if (!check.misspelled()) {
                log.trace("suggest({}): spelled correctly", word);
                return null;
            }

            MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
            int hr = call(checker, SLOT_CHECKER_SUGGEST, MH_THIS_PTR_PTR, wide, out);
            if (hr != S_OK && hr != S_FALSE) {
                log.warn("ISpellChecker::Suggest({}) failed: 0x{}", word, Integer.toHexString(hr));
                return List.of();
            }
            MemorySegment enumString = out.get(ValueLayout.ADDRESS, 0);
            try {
                List<String> items = drainEnumString(arena, enumString);
                items.remove(word);  // Suggest may echo the word itself
                String replacement = check.replacement();
                if (replacement != null && !replacement.isEmpty() && !replacement.equals(word)) {
                    items.remove(replacement);
                    items.add(0, replacement);
                }
                log.trace("suggest({}): {}", word, items);
                return items;
            } finally {
                release(enumString);
            }
        }
    }

    private record CheckResult(boolean misspelled, String replacement) {}

    /**
     * ISpellChecker::Check on one word: misspelled when the error enumeration is non-empty.
     * Carries the first error's replacement when its corrective action is REPLACE.
     */
    private CheckResult check(Arena arena, MemorySegment wide, String word) {
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr = call(checker, SLOT_CHECKER_CHECK, MH_THIS_PTR_PTR, wide, out);
        if (hr != S_OK) {
            log.warn("ISpellChecker::Check({}) failed: 0x{}", word, Integer.toHexString(hr));
            return new CheckResult(false, null);
        }
        MemorySegment errors = out.get(ValueLayout.ADDRESS, 0);
        try {
            MemorySegment errorOut = arena.allocate(ValueLayout.ADDRESS);
            int next = call(errors, SLOT_ENUM_ERROR_NEXT, MH_THIS_PTR, errorOut);
            if (next != S_OK) {
                return new CheckResult(false, null);  // S_FALSE: no errors
            }
            MemorySegment error = errorOut.get(ValueLayout.ADDRESS, 0);
            try {
                String replacement = null;
                MemorySegment action = arena.allocate(ValueLayout.JAVA_INT);
                if (call(error, SLOT_ERROR_CORRECTIVE_ACTION, MH_THIS_PTR, action) == S_OK
                        && action.get(ValueLayout.JAVA_INT, 0) == CORRECTIVE_ACTION_REPLACE) {
                    MemorySegment strOut = arena.allocate(ValueLayout.ADDRESS);
                    if (call(error, SLOT_ERROR_REPLACEMENT, MH_THIS_PTR, strOut) == S_OK) {
                        MemorySegment str = strOut.get(ValueLayout.ADDRESS, 0);
                        replacement = fromWideString(str);
                        coTaskMemFree(str);
                    }
                }
                return new CheckResult(true, replacement);
            } finally {
                release(error);
            }
        } finally {
            release(errors);
        }
    }

    /** Adds the word to the user's Windows custom dictionary (all Windows spell check clients see it). */
    public void add(String word) {
        ensureAlive();
        try (Arena arena = Arena.ofConfined()) {
            int hr = call(checker, SLOT_CHECKER_ADD, MH_THIS_PTR, toWideString(arena, word));
            if (hr != S_OK) log.warn("ISpellChecker::Add({}) failed: 0x{}", word, Integer.toHexString(hr));
        }
    }

    /** Ignores the word for the lifetime of this checker instance. */
    public void ignore(String word) {
        ensureAlive();
        try (Arena arena = Arena.ofConfined()) {
            int hr = call(checker, SLOT_CHECKER_IGNORE, MH_THIS_PTR, toWideString(arena, word));
            if (hr != S_OK) log.warn("ISpellChecker::Ignore({}) failed: 0x{}", word, Integer.toHexString(hr));
        }
    }

    public void dispose() {
        if (checker != null) {
            release(checker);
            checker = null;
        }
    }

    // ---------------------------------------------------------------- internals

    private static MemorySegment createFactory(Arena arena) {
        MemorySegment clsid = arena.allocate(16);
        clsid.copyFrom(MemorySegment.ofArray(CLSID_SpellCheckerFactory));
        MemorySegment iid = arena.allocate(16);
        iid.copyFrom(MemorySegment.ofArray(IID_ISpellCheckerFactory));
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr;
        try {
            hr = (int) CO_CREATE_INSTANCE.invokeExact(clsid, MemorySegment.NULL, CLSCTX_INPROC_SERVER, iid, out);
        } catch (Throwable t) {
            throw new AssertionError("CoCreateInstance downcall failed", t);
        }
        if (hr != S_OK) {
            throw new IllegalStateException("CoCreateInstance(SpellCheckerFactory) failed: 0x" + Integer.toHexString(hr));
        }
        return out.get(ValueLayout.ADDRESS, 0);
    }

    private static boolean isSupported(Arena arena, MemorySegment factory, String tag) {
        MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
        int hr = call(factory, SLOT_FACTORY_IS_SUPPORTED, MH_THIS_PTR_PTR, toWideString(arena, tag), out);
        if (hr != S_OK) {
            log.warn("ISpellCheckerFactory::IsSupported({}) failed: 0x{}", tag, Integer.toHexString(hr));
            return false;
        }
        return out.get(ValueLayout.JAVA_INT, 0) != 0;
    }

    /** Pulls every string out of an IEnumString, freeing each CoTaskMem string as it goes. */
    private static List<String> drainEnumString(Arena arena, MemorySegment enumString) {
        List<String> items = new ArrayList<>();
        if (enumString.equals(MemorySegment.NULL)) return items;
        MemorySegment slot = arena.allocate(ValueLayout.ADDRESS);
        MemorySegment fetched = arena.allocate(ValueLayout.JAVA_INT);
        while (true) {
            fetched.set(ValueLayout.JAVA_INT, 0, 0);
            int hr;
            try {
                hr = (int) MH_THIS_INT_PTR_PTR.invokeExact(vtableSlot(enumString, SLOT_ENUM_NEXT), enumString, 1, slot, fetched);
            } catch (Throwable t) {
                throw new AssertionError("IEnumString::Next downcall failed", t);
            }
            if (hr != S_OK || fetched.get(ValueLayout.JAVA_INT, 0) == 0) break;
            MemorySegment str = slot.get(ValueLayout.ADDRESS, 0);
            items.add(fromWideString(str));
            coTaskMemFree(str);
        }
        return items;
    }

    private static void coTaskMemFree(MemorySegment ptr) {
        if (ptr == null || ptr.equals(MemorySegment.NULL)) return;
        try {
            CO_TASK_MEM_FREE.invokeExact(ptr);
        } catch (Throwable t) {
            throw new AssertionError("CoTaskMemFree downcall failed", t);
        }
    }

    private void ensureAlive() {
        if (checker == null) throw new IllegalStateException("spell checker disposed");
    }

    private static int call(MemorySegment obj, int slot, MethodHandle mh, MemorySegment a) {
        try {
            return (int) mh.invokeExact(vtableSlot(obj, slot), obj, a);
        } catch (Throwable t) {
            throw new AssertionError("COM downcall failed (slot " + slot + ")", t);
        }
    }

    private static int call(MemorySegment obj, int slot, MethodHandle mh, MemorySegment a, MemorySegment b) {
        try {
            return (int) mh.invokeExact(vtableSlot(obj, slot), obj, a, b);
        } catch (Throwable t) {
            throw new AssertionError("COM downcall failed (slot " + slot + ")", t);
        }
    }

    private static void release(MemorySegment obj) {
        if (obj == null || obj.equals(MemorySegment.NULL)) return;
        try {
            int ignored = (int) MH_THIS.invokeExact(vtableSlot(obj, SLOT_RELEASE), obj);
        } catch (Throwable t) {
            log.error("IUnknown::Release failed", t);
        }
    }

    /** Function pointer at vtable[slot] of a COM object. */
    private static MemorySegment vtableSlot(MemorySegment obj, int slot) {
        MemorySegment vtbl = obj.reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0);
        return vtbl.reinterpret((slot + 1) * ValueLayout.ADDRESS.byteSize())
                .getAtIndex(ValueLayout.ADDRESS, slot);
    }

    private static MemorySegment toWideString(Arena arena, String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(bytes.length + 2);
        seg.copyFrom(MemorySegment.ofArray(bytes));
        seg.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);
        return seg;
    }

    private static String fromWideString(MemorySegment seg) {
        if (seg == null || seg.equals(MemorySegment.NULL)) return "";
        MemorySegment unbounded = seg.reinterpret(Long.MAX_VALUE);
        int len = 0;
        while (unbounded.get(ValueLayout.JAVA_SHORT, len * 2L) != 0) {
            len++;
        }
        byte[] bytes = new byte[len * 2];
        MemorySegment.copy(unbounded, ValueLayout.JAVA_BYTE, 0, bytes, 0, bytes.length);
        return new String(bytes, StandardCharsets.UTF_16LE);
    }
}
