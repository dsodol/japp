package com.sodol.japp.webview2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicInteger;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * The options object CreateCoreWebView2EnvironmentWithOptions reads, as a COM object built from FFM
 * upcalls. The SDK's ready-made one (CoreWebView2EnvironmentOptions in WebView2EnvironmentOptions.h)
 * is a C++ template class; WebView2Loader.dll does not export it.
 *
 * <p>One object with two vtables: ICoreWebView2EnvironmentOptions (also its IUnknown identity) and
 * ICoreWebView2EnvironmentOptions6. QueryInterface for ICoreWebView2EnvironmentOptions2..5 answers
 * E_NOINTERFACE, which the runtime takes as their defaults. Values match the SDK object's defaults
 * except AreBrowserExtensionsEnabled. The object is read-only: put_* calls succeed and change nothing.
 * Stubs and vtables live in the owning DS_WebView2's arena.
 */
final class WebView2EnvironmentOptions {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** CORE_WEBVIEW_TARGET_PRODUCT_VERSION of SDK 1.0.2210.55, the first SDK with browser extensions. */
    private static final String TARGET_COMPATIBLE_BROWSER_VERSION = "120.0.2210.55";

    private static final FunctionDescriptor GET_OR_PUT = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
    private static final FunctionDescriptor PUT_BOOL = FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT);

    private final Arena arena;
    private final String additionalBrowserArguments;
    private final boolean browserExtensionsEnabled;
    private final AtomicInteger refCount = new AtomicInteger(1);
    /** ICoreWebView2EnvironmentOptions*: the pointer handed to the loader. */
    private final MemorySegment options;
    /** ICoreWebView2EnvironmentOptions6*: the same object seen through its second vtable. */
    private final MemorySegment options6;

    WebView2EnvironmentOptions(Arena arena, String additionalBrowserArguments, boolean browserExtensionsEnabled) {
        this.arena = arena;
        this.additionalBrowserArguments = additionalBrowserArguments;
        this.browserExtensionsEnabled = browserExtensionsEnabled;

        MemorySegment vtbl = arena.allocate(ADDRESS.byteSize() * 11, ADDRESS.byteAlignment());
        setIUnknown(vtbl);
        vtbl.setAtIndex(ADDRESS, 3, stringGetter("AdditionalBrowserArguments", additionalBrowserArguments));
        vtbl.setAtIndex(ADDRESS, 4, ignoredPut("AdditionalBrowserArguments"));
        vtbl.setAtIndex(ADDRESS, 5, stringGetter("Language", null));
        vtbl.setAtIndex(ADDRESS, 6, ignoredPut("Language"));
        vtbl.setAtIndex(ADDRESS, 7, stringGetter("TargetCompatibleBrowserVersion", TARGET_COMPATIBLE_BROWSER_VERSION));
        vtbl.setAtIndex(ADDRESS, 8, ignoredPut("TargetCompatibleBrowserVersion"));
        vtbl.setAtIndex(ADDRESS, 9, boolGetter("AllowSingleSignOnUsingOSPrimaryAccount", false));
        vtbl.setAtIndex(ADDRESS, 10, ignoredBoolPut("AllowSingleSignOnUsingOSPrimaryAccount"));
        options = arena.allocate(ADDRESS);
        options.set(ADDRESS, 0, vtbl);

        MemorySegment vtbl6 = arena.allocate(ADDRESS.byteSize() * 5, ADDRESS.byteAlignment());
        setIUnknown(vtbl6);
        vtbl6.setAtIndex(ADDRESS, 3, boolGetter("AreBrowserExtensionsEnabled", browserExtensionsEnabled));
        vtbl6.setAtIndex(ADDRESS, 4, ignoredBoolPut("AreBrowserExtensionsEnabled"));
        options6 = arena.allocate(ADDRESS);
        options6.set(ADDRESS, 0, vtbl6);
    }

    /** The ICoreWebView2EnvironmentOptions pointer for CreateCoreWebView2EnvironmentWithOptions. */
    MemorySegment pointer() {
        return options;
    }

    // ========== IUnknown ==========

    private void setIUnknown(MemorySegment vtbl) {
        vtbl.setAtIndex(ADDRESS, 0, instanceUpcall("queryInterface",
                MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS)));
        vtbl.setAtIndex(ADDRESS, 1, instanceUpcall("addRef", MethodType.methodType(int.class, MemorySegment.class),
                FunctionDescriptor.of(JAVA_INT, ADDRESS)));
        vtbl.setAtIndex(ADDRESS, 2, instanceUpcall("release", MethodType.methodType(int.class, MemorySegment.class),
                FunctionDescriptor.of(JAVA_INT, ADDRESS)));
    }

    // The [out] pointer checks below return E_POINTER as the SDK object does; writing through a NULL
    // pointer from an upcall would take the whole JVM down instead of failing the one call.

    @SuppressWarnings("unused")
    private int queryInterface(MemorySegment self, MemorySegment riid, MemorySegment ppv) {
        try {
            if (ppv.address() == 0) return ComSupport.E_POINTER;
            MemorySegment out = ppv.reinterpret(ADDRESS.byteSize());
            MemorySegment result;
            if (ComSupport.sameGuid(riid, ComSupport.IID_IUnknown)
                    || ComSupport.sameGuid(riid, ComSupport.IID_ICoreWebView2EnvironmentOptions)) {
                result = options;
            } else if (ComSupport.sameGuid(riid, ComSupport.IID_ICoreWebView2EnvironmentOptions6)) {
                result = options6;
            } else {
                log.trace("Environment options: QueryInterface {} -> E_NOINTERFACE", ComSupport.guidString(riid));
                out.set(ADDRESS, 0, MemorySegment.NULL);
                return ComSupport.E_NOINTERFACE;
            }
            log.trace("Environment options: QueryInterface {} -> S_OK", ComSupport.guidString(riid));
            refCount.incrementAndGet();
            out.set(ADDRESS, 0, result);
            return ComSupport.S_OK;
        } catch (Throwable t) {
            log.error("Environment options: QueryInterface failed", t);
            return ComSupport.E_NOINTERFACE;
        }
    }

    @SuppressWarnings("unused")
    private int addRef(MemorySegment self) {
        return refCount.incrementAndGet();
    }

    @SuppressWarnings("unused")
    private int release(MemorySegment self) {
        return refCount.decrementAndGet();
    }

    // ========== Properties ==========

    private MemorySegment stringGetter(String property, String value) {
        return staticUpcall("getString",
                MethodType.methodType(int.class, String.class, String.class, MemorySegment.class, MemorySegment.class),
                GET_OR_PUT, property, value);
    }

    private MemorySegment boolGetter(String property, boolean value) {
        return staticUpcall("getBool",
                MethodType.methodType(int.class, String.class, boolean.class, MemorySegment.class, MemorySegment.class),
                GET_OR_PUT, property, value);
    }

    private MemorySegment ignoredPut(String property) {
        return staticUpcall("ignorePut", MethodType.methodType(int.class, String.class, MemorySegment.class, MemorySegment.class),
                GET_OR_PUT, property);
    }

    private MemorySegment ignoredBoolPut(String property) {
        return staticUpcall("ignoreBoolPut", MethodType.methodType(int.class, String.class, MemorySegment.class, int.class),
                PUT_BOOL, property);
    }

    /** get_X(LPWSTR* value): a CoTaskMemAlloc'd copy the runtime frees, or NULL for "not set". */
    @SuppressWarnings("unused")
    private static int getString(String property, String value, MemorySegment self, MemorySegment out) {
        try {
            if (out.address() == 0) return ComSupport.E_POINTER;
            log.trace("Environment options: get_{} -> {}", property, value);
            out.reinterpret(ADDRESS.byteSize()).set(ADDRESS, 0,
                    value == null ? MemorySegment.NULL : ComSupport.coTaskMemString(value));
            return ComSupport.S_OK;
        } catch (Throwable t) {
            log.error("Environment options: get_{} failed", property, t);
            return ComSupport.E_POINTER;
        }
    }

    /** get_X(BOOL* value). */
    @SuppressWarnings("unused")
    private static int getBool(String property, boolean value, MemorySegment self, MemorySegment out) {
        try {
            if (out.address() == 0) return ComSupport.E_POINTER;
            log.trace("Environment options: get_{} -> {}", property, value);
            out.reinterpret(JAVA_INT.byteSize()).set(JAVA_INT, 0, value ? 1 : 0);
            return ComSupport.S_OK;
        } catch (Throwable t) {
            log.error("Environment options: get_{} failed", property, t);
            return ComSupport.E_POINTER;
        }
    }

    @SuppressWarnings("unused")
    private static int ignorePut(String property, MemorySegment self, MemorySegment value) {
        log.debug("Environment options: put_{} ignored (read-only options object)", property);
        return ComSupport.S_OK;
    }

    @SuppressWarnings("unused")
    private static int ignoreBoolPut(String property, MemorySegment self, int value) {
        log.debug("Environment options: put_{}({}) ignored (read-only options object)", property, value);
        return ComSupport.S_OK;
    }

    // ========== Upcall stubs ==========

    /** An upcall stub calling instance method {@code method} on this object. */
    private MemorySegment instanceUpcall(String method, MethodType type, FunctionDescriptor descriptor) {
        try {
            MethodHandle handle = MethodHandles.lookup()
                    .findVirtual(WebView2EnvironmentOptions.class, method, type).bindTo(this);
            return Linker.nativeLinker().upcallStub(handle, descriptor, arena);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No upcall target " + method + type, e);
        }
    }

    /** An upcall stub calling static method {@code method} with its leading arguments fixed to {@code bound}. */
    private MemorySegment staticUpcall(String method, MethodType type, FunctionDescriptor descriptor, Object... bound) {
        try {
            MethodHandle handle = MethodHandles.lookup().findStatic(WebView2EnvironmentOptions.class, method, type);
            return Linker.nativeLinker().upcallStub(MethodHandles.insertArguments(handle, 0, bound), descriptor, arena);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No upcall target " + method + type, e);
        }
    }

    @Override
    public String toString() {
        return "WebView2EnvironmentOptions[extensions=" + browserExtensionsEnabled
                + ", args=" + additionalBrowserArguments + ", refs=" + refCount.get() + "]";
    }
}
