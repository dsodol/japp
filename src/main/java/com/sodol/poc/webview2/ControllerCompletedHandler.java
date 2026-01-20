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
 * Callback handler for WebView2 controller creation completion.
 * 
 * <p>This handler implements {@code ICoreWebView2CreateCoreWebView2ControllerCompletedHandler},
 * which is invoked by WebView2 when {@code CreateCoreWebView2Controller} completes.</p>
 * 
 * <h2>COM Interface</h2>
 * <pre>{@code
 * interface ICoreWebView2CreateCoreWebView2ControllerCompletedHandler : IUnknown {
 *     HRESULT Invoke(HRESULT errorCode, ICoreWebView2Controller* controller);
 * }
 * }</pre>
 * 
 * <h2>Usage</h2>
 * <pre>{@code
 * var handler = new ControllerCompletedHandler(arena, (hr, ctrl) -> {
 *     if (hr == 0) {
 *         // Controller created successfully
 *         // ctrl is ICoreWebView2Controller pointer
 *         // Can now get ICoreWebView2 via get_CoreWebView2()
 *     }
 * });
 * 
 * // env is ICoreWebView2Environment from EnvironmentCompletedHandler
 * environment.CreateCoreWebView2Controller(hwnd, handler.getPointer());
 * }</pre>
 * 
 * @author Sodol POC
 * @since 1.0
 */
public class ControllerCompletedHandler extends ComCallback {
    private static final Logger log = LoggerFactory.getLogger(ControllerCompletedHandler.class);

    /** The user-provided callback to invoke on completion */
    private final BiConsumer<Integer, MemorySegment> callback;
    
    /**
     * Creates a new controller completion handler.
     * 
     * @param arena    the arena for memory allocation (must outlive async operation)
     * @param callback called when controller creation completes, receiving
     *                 (HRESULT errorCode, ICoreWebView2Controller* controller)
     */
    public ControllerCompletedHandler(Arena arena, BiConsumer<Integer, MemorySegment> callback) {
        super(arena,
              ICoreWebView2CreateCoreWebView2ControllerCompletedHandler.layout(),
              ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.layout());
        this.callback = callback;
        setupVtbl();
    }
    
    /**
     * Sets up the vtable with function pointers for all interface methods.
     */
    private void setupVtbl() {
        // IUnknown methods
        ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.QueryInterface(
            vtbl, createQueryInterfaceStub(this, arena));
        ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.AddRef(
            vtbl, createAddRefStub(this, arena));
        ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.Release(
            vtbl, createReleaseStub(this, arena));
        
        // Interface-specific method
        ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.Invoke(
            vtbl, createInvokeStub());
    }
    
    /**
     * Creates the upcall stub for the Invoke method.
     */
    private MemorySegment createInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                .findVirtual(ControllerCompletedHandler.class, "invoke",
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
     * Called by WebView2 when controller creation completes.
     * 
     * <p>This method is invoked from native code via the upcall stub.</p>
     * 
     * @param self       pointer to this handler (for COM ABI compatibility)
     * @param errorCode  HRESULT indicating success (0) or failure
     * @param controller pointer to the created ICoreWebView2Controller, or NULL on failure
     * @return S_OK (0) always
     */
    @SuppressWarnings("unused") // Called via reflection
    private int invoke(MemorySegment self, int errorCode, MemorySegment controller) {
        log.trace("invoke: self=0x{}, errorCode=0x{}, controller.address=0x{}",
            Long.toHexString(self.address()), Integer.toHexString(errorCode), Long.toHexString(controller.address()));

        try {
            callback.accept(errorCode, controller);
            log.trace("invoke: callback completed successfully");
        } catch (Exception e) {
            log.trace("invoke: callback threw exception", e);
        }

        return 0; // S_OK
    }
}
