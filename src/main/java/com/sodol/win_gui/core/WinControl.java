package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.ffm.Windows_h;

/**
 * Base class for Win32 controls (buttons, labels, etc.)
 */
public abstract class WinControl {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected WinWindow parent;
    protected MemorySegment hwnd;
    protected int controlId;
    protected String text;
    protected int x, y, width, height;

    public WinControl(String text, int x, int y, int width, int height) {
        this.text = text;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * Create the control. Called by WinWindow.addControl().
     */
    public void create() {
        Arena arena = parent.app().arena();

        // Window class name (e.g. "BUTTON", "STATIC")
        MemorySegment className = arena.allocateFrom(windowClass(), StandardCharsets.UTF_16LE);
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Control text
        MemorySegment controlText = arena.allocateFrom(text, StandardCharsets.UTF_16LE);
        MemorySegment controlTextZ = arena.allocate(controlText.byteSize() + 2);
        controlTextZ.copyFrom(controlText);

        int style = windowStyle();

        hwnd = Windows_h.CreateWindowExW(
            0,                              // dwExStyle
            classNameZ,                     // lpClassName
            controlTextZ,                   // lpWindowName (control text)
            style,                          // dwStyle
            x, y, width, height,            // position and size
            parent.hwnd(),                  // hWndParent
            MemorySegment.ofAddress(controlId), // hMenu (used as control ID for child windows)
            parent.app().hInstance(),       // hInstance
            MemorySegment.NULL              // lpParam
        );

        if (hwnd.address() == 0) {
            log.error("CreateWindowExW failed for control: {}", windowClass());
            return;
        }

        log.debug("Control created: class={}, id={}, hwnd={}", windowClass(), controlId, hwnd.address());
    }

    /**
     * Set control text.
     */
    public void setText(String newText) {
        this.text = newText;
        Arena arena = parent.app().arena();
        MemorySegment textSeg = arena.allocateFrom(newText, StandardCharsets.UTF_16LE);
        MemorySegment textZ = arena.allocate(textSeg.byteSize() + 2);
        textZ.copyFrom(textSeg);
        Windows_h.SetWindowTextW(hwnd, textZ);
    }

    /**
     * Get control text.
     */
    public String getText() {
        return text;
    }

    /**
     * Handle WM_COMMAND notification. Override in subclasses.
     */
    public void handleCommand(int notificationCode) {
        // Default: do nothing
    }

    // ============ Abstract methods ============

    /**
     * Return the Win32 window class name (e.g. "BUTTON", "STATIC", "COMBOBOX").
     */
    protected abstract String windowClass();

    /**
     * Return the Win32 window style flags.
     */
    protected abstract int windowStyle();

    // ============ Accessors ============

    public MemorySegment hwnd() {
        return hwnd;
    }

    public int controlId() {
        return controlId;
    }
}
