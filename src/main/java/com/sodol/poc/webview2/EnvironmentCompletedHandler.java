/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 */
package com.sodol.poc.webview2;

import java.lang.foreign.*;
import java.lang.invoke.*;
import java.util.function.BiConsumer;

import dev.webview2.ffi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Callback handler for WebView2 environment creation completion.
 * 
 * <p>This handler implements {@code ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler},
 * which is invoked by WebView2 when {@code CreateCoreWebView2EnvironmentWithOptions} completes.</p>
 * 
 * <h2>COM Interface</h2>
 * <pre>{@code
 * interface ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler : IUnknown {
 *     HRESULT Invoke(HRESULT errorCode, ICoreWebView2Environment* environment);
 * }
 * }</pre>
 * 
 * <h2>Usage</h2>
 * <pre>{@code
 * var handler = new EnvironmentCompletedHandler(arena, (hr, env) -> {
 *     if (hr == 0) {
 *         // Environment created successfully
 *         // env is ICoreWebView2Environment pointer
 *     }
 * });
 * 
 * WebView2.CreateCoreWebView2EnvironmentWithOptions(
 *     NULL, NULL, NULL, handler.getPointer()
 * );
 * }</pre>
 * 
 * @author Sodol POC
 * @since 1.0
 */
public class EnvironmentCompletedHandler extends ComCallback {
    private static final Logger log = LoggerFactory.getLogger(EnvironmentCompletedHandler.class);

    /** The user-provided callback to invoke on completion */
    private final BiConsumer<Integer, MemorySegment> callback;
    
    /**
     * IID for ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler.
     * {4E8A455-9EA2-4A18-8E80-8D79270AF6AE}
     */
    private static final byte[] IID_HANDLER = {
        (byte)0x4e, (byte)0x85, (byte)0x01, (byte)0x4e,
        (byte)0xe2, (byte)0x2a,
        (byte)0x18, (byte)0x4a,
        (byte)0x8e, (byte)0x80,
        (byte)0x8d, (byte)0x79, (byte)0x27, (byte)0x0a, (byte)0xf6, (byte)0xae
    };
    
    /**
     * Creates a new environment completion handler.
     * 
     * @param arena    the arena for memory allocation (must outlive async operation)
     * @param callback called when environment creation completes, receiving
     *                 (HRESULT errorCode, ICoreWebView2Environment* environment)
     */
    public EnvironmentCompletedHandler(Arena arena, BiConsumer<Integer, MemorySegment> callback) {
        super(arena, 
              ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler.layout(),
              ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.layout());
        this.callback = callback;
        setupVtbl();
    }
    
    /**
     * Sets up the vtable with function pointers for all interface methods.
     */
    private void setupVtbl() {
        // IUnknown methods
        ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.QueryInterface(
            vtbl, createQueryInterfaceStub(this, arena));
        ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.AddRef(
            vtbl, createAddRefStub(this, arena));
        ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.Release(
            vtbl, createReleaseStub(this, arena));
        
        // Interface-specific method
        ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.Invoke(
            vtbl, createInvokeStub());
    }
    
    /**
     * Creates the upcall stub for the Invoke method.
     */
    private MemorySegment createInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                .findVirtual(EnvironmentCompletedHandler.class, "invoke",
                    MethodType.methodType(int.class, 
                        MemorySegment.class, int.class, MemorySegment.class))
                .bindTo(this);
            
            FunctionDescriptor fd = FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS
            );
            
            return Linker.nativeLinker().upcallStub(mh, fd, arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to create Invoke stub", e);
        }
    }
    
    /**
     * Called by WebView2 when environment creation completes.
     * 
     * <p>This method is invoked from native code via the upcall stub.</p>
     * 
     * @param self        pointer to this handler (for COM ABI compatibility)
     * @param errorCode   HRESULT indicating success (0) or failure
     * @param environment pointer to the created ICoreWebView2Environment, or NULL on failure
     * @return S_OK (0) always
     */
    @SuppressWarnings("unused") // Called via reflection
    private int invoke(MemorySegment self, int errorCode, MemorySegment environment) {
        log.trace("invoke: self=0x{}, errorCode=0x{}, environment.address=0x{}",
            Long.toHexString(self.address()), Integer.toHexString(errorCode), Long.toHexString(environment.address()));

        try {
            callback.accept(errorCode, environment);
            log.trace("invoke: callback completed successfully");
        } catch (Exception e) {
            log.trace("invoke: callback threw exception", e);
        }

        return 0; // S_OK
    }
    
    @Override
    protected boolean matchesInterfaceIid(byte[] iid) {
        return iidEquals(iid, IID_HANDLER);
    }
}
