/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 * 
 * This code demonstrates using Java's Foreign Function & Memory API
 * to interact with Microsoft WebView2 COM interfaces.
 */
package com.sodol.poc.webview2;

import java.lang.foreign.*;
import java.lang.invoke.*;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Base class for implementing COM callback handlers using Java FFM.
 * 
 * <p>COM (Component Object Model) interfaces in Windows use a vtable-based
 * approach where each object has a pointer to a table of function pointers.
 * All COM interfaces inherit from IUnknown, which provides three methods:</p>
 * 
 * <ul>
 *   <li>{@code QueryInterface} - Query for other interfaces</li>
 *   <li>{@code AddRef} - Increment reference count</li>
 *   <li>{@code Release} - Decrement reference count</li>
 * </ul>
 * 
 * <p>This class handles the IUnknown implementation, allowing subclasses
 * to focus on implementing their specific callback methods.</p>
 * 
 * <h2>Memory Layout</h2>
 * <pre>
 * Instance struct:          VTable struct:
 * ┌──────────────┐          ┌──────────────────────┐
 * │ lpVtbl ──────┼─────────▶│ QueryInterface ptr   │
 * └──────────────┘          │ AddRef ptr           │
 *                           │ Release ptr          │
 *                           │ Invoke ptr (etc.)    │
 *                           └──────────────────────┘
 * </pre>
 * 
 * <h2>Usage Example</h2>
 * <pre>{@code
 * public class MyHandler extends ComCallback {
 *     public MyHandler(Arena arena) {
 *         super(arena, MyHandlerStruct.layout(), MyHandlerVtbl.layout());
 *         // Set up vtable function pointers...
 *     }
 * }
 * }</pre>
 * 
 * @author Sodol POC
 * @since 1.0
 */
public abstract class ComCallback implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(ComCallback.class);

    /** The arena managing native memory for this callback */
    protected final Arena arena;
    
    /** The COM object instance (struct containing lpVtbl pointer) */
    protected final MemorySegment instance;
    
    /** The vtable containing function pointers */
    protected final MemorySegment vtbl;
    
    /** Reference counter for COM AddRef/Release */
    protected final AtomicInteger refCount = new AtomicInteger(1);
    
    /** IID for IUnknown: {00000000-0000-0000-C000-000000000046} */
    private static final byte[] IID_IUNKNOWN = {
        0x00, 0x00, 0x00, 0x00,
        0x00, 0x00,
        0x00, 0x00,
        (byte)0xC0, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x46
    };
    
    /**
     * Constructs a new COM callback handler.
     * 
     * @param arena          the arena for memory allocation (must outlive the callback)
     * @param instanceLayout the memory layout of the COM instance struct
     * @param vtblLayout     the memory layout of the vtable struct
     */
    protected ComCallback(Arena arena, MemoryLayout instanceLayout, MemoryLayout vtblLayout) {
        this.arena = arena;
        this.vtbl = arena.allocate(vtblLayout);
        this.instance = arena.allocate(instanceLayout);

        // First field of instance is always lpVtbl pointer
        instance.set(ValueLayout.ADDRESS, 0, vtbl);
        log.trace("ComCallback: created instance.address=0x{}, vtbl.address=0x{}",
            Long.toHexString(instance.address()), Long.toHexString(vtbl.address()));
    }
    
    /**
     * Returns the COM object pointer to pass to native code.
     * 
     * <p>This pointer can be passed to any WebView2 API that expects
     * a callback handler interface pointer.</p>
     * 
     * @return the native memory segment representing this COM object
     */
    public MemorySegment getPointer() {
        return instance;
    }
    
    /**
     * Returns the current reference count.
     * 
     * @return the number of outstanding references
     */
    public int getReferenceCount() {
        return refCount.get();
    }
    
    /**
     * Implements IUnknown::QueryInterface.
     * 
     * <p>This default implementation supports IUnknown and any interface
     * IIDs reported by {@link #matchesInterfaceIid(byte[])}.</p>
     * 
     * @param self      pointer to this COM object (unused, for COM ABI)
     * @param riid      pointer to the requested interface IID
     * @param ppvObject output pointer for the interface
     * @return HRESULT (S_OK=0 on success, E_NOINTERFACE=0x80004002 on failure)
     */
    protected int queryInterface(MemorySegment self, MemorySegment riid, MemorySegment ppvObject) {
        byte[] requestedIid = riid.reinterpret(16).toArray(ValueLayout.JAVA_BYTE);
        log.trace("queryInterface: self=0x{}, riid={}", Long.toHexString(self.address()), iidToString(requestedIid));

        // Check for IUnknown or specific interface
        if (iidEquals(requestedIid, IID_IUNKNOWN) || matchesInterfaceIid(requestedIid)) {
            ppvObject.set(ValueLayout.ADDRESS, 0, instance);
            addRef(self);
            log.trace("queryInterface: returning S_OK, ppvObject set to instance");
            return 0; // S_OK
        }

        ppvObject.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
        log.trace("queryInterface: returning E_NOINTERFACE");
        return 0x80004002; // E_NOINTERFACE
    }
    
    /**
     * Checks if the given IID matches this callback's specific interface.
     * 
     * <p>Subclasses should override this to return {@code true} for their
     * specific interface IID.</p>
     * 
     * @param iid the interface ID to check (16 bytes)
     * @return true if this callback implements the requested interface
     */
    protected boolean matchesInterfaceIid(byte[] iid) {
        return false;
    }
    
    /**
     * Implements IUnknown::AddRef.
     * 
     * @param self pointer to this COM object (unused)
     * @return the new reference count
     */
    protected int addRef(MemorySegment self) {
        int count = refCount.incrementAndGet();
        log.trace("addRef: self=0x{}, newCount={}", Long.toHexString(self.address()), count);
        return count;
    }
    
    /**
     * Implements IUnknown::Release.
     * 
     * <p>When the reference count reaches zero, {@link #onRelease()} is called.</p>
     * 
     * @param self pointer to this COM object (unused)
     * @return the new reference count
     */
    protected int release(MemorySegment self) {
        int count = refCount.decrementAndGet();
        log.trace("release: self=0x{}, newCount={}", Long.toHexString(self.address()), count);
        if (count == 0) {
            log.trace("release: refCount reached 0, calling onRelease");
            onRelease();
        }
        return count;
    }
    
    /**
     * Called when the reference count reaches zero.
     * 
     * <p>Subclasses can override to perform cleanup. Note that the Arena
     * still manages the native memory lifecycle.</p>
     */
    protected void onRelease() {
        // Subclasses can override
    }
    
    /**
     * Compares two IIDs for equality.
     * 
     * @param a first IID (16 bytes)
     * @param b second IID (16 bytes)
     * @return true if the IIDs are equal
     */
    protected static boolean iidEquals(byte[] a, byte[] b) {
        if (a.length != 16 || b.length != 16) return false;
        for (int i = 0; i < 16; i++) {
            if (a[i] != b[i]) return false;
        }
        return true;
    }

    /**
     * Formats an IID as a hex string for logging.
     */
    private static String iidToString(byte[] iid) {
        if (iid == null || iid.length != 16) return "null";
        StringBuilder sb = new StringBuilder(36);
        for (int i = 0; i < 16; i++) {
            sb.append(String.format("%02x", iid[i] & 0xff));
            if (i == 3 || i == 5 || i == 7 || i == 9) sb.append('-');
        }
        return sb.toString();
    }

    /**
     * Creates an upcall stub for QueryInterface.
     * 
     * @param callback the callback instance to bind
     * @param arena    the arena for stub allocation
     * @return a function pointer suitable for the vtable
     */
    protected static MemorySegment createQueryInterfaceStub(ComCallback callback, Arena arena) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                .findVirtual(ComCallback.class, "queryInterface",
                    MethodType.methodType(int.class, 
                        MemorySegment.class, MemorySegment.class, MemorySegment.class))
                .bindTo(callback);
            
            FunctionDescriptor fd = FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS
            );
            
            return Linker.nativeLinker().upcallStub(mh, fd, arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to create QueryInterface stub", e);
        }
    }
    
    /**
     * Creates an upcall stub for AddRef.
     * 
     * @param callback the callback instance to bind
     * @param arena    the arena for stub allocation
     * @return a function pointer suitable for the vtable
     */
    protected static MemorySegment createAddRefStub(ComCallback callback, Arena arena) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                .findVirtual(ComCallback.class, "addRef",
                    MethodType.methodType(int.class, MemorySegment.class))
                .bindTo(callback);
            
            FunctionDescriptor fd = FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS
            );
            
            return Linker.nativeLinker().upcallStub(mh, fd, arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to create AddRef stub", e);
        }
    }
    
    /**
     * Creates an upcall stub for Release.
     * 
     * @param callback the callback instance to bind
     * @param arena    the arena for stub allocation
     * @return a function pointer suitable for the vtable
     */
    protected static MemorySegment createReleaseStub(ComCallback callback, Arena arena) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                .findVirtual(ComCallback.class, "release",
                    MethodType.methodType(int.class, MemorySegment.class))
                .bindTo(callback);
            
            FunctionDescriptor fd = FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS
            );
            
            return Linker.nativeLinker().upcallStub(mh, fd, arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to create Release stub", e);
        }
    }
    
    @Override
    public void close() {
        // Arena manages memory; subclasses can override for additional cleanup
    }
}
