package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;

import com.sodol.win_gui.ffm.Windows_h;

/**
 * Base class for Win32 controls (buttons, labels, etc.)
 * Has a native window handle (hwnd) and can be styled.
 */
public abstract class WinControl extends WinWidget {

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
     * Create the native control. Called by WinContainer.addControl().
     */
    public void create() {
        Arena arena = getArena();

        // Window class name (e.g. "BUTTON", "STATIC")
        MemorySegment className = arena.allocateFrom(windowClass(), StandardCharsets.UTF_16LE);
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Control text
        MemorySegment controlText = arena.allocateFrom(text != null ? text : "", StandardCharsets.UTF_16LE);
        MemorySegment controlTextZ = arena.allocate(controlText.byteSize() + 2);
        controlTextZ.copyFrom(controlText);

        int style = windowStyle();

        hwnd = Windows_h.CreateWindowExW(
            0,                              // dwExStyle
            classNameZ,                     // lpClassName
            controlTextZ,                   // lpWindowName (control text)
            style,                          // dwStyle
            x, y, width, height,            // position and size
            getParentContainer().hwnd(),    // hWndParent
            MemorySegment.ofAddress(controlId), // hMenu (used as control ID for child windows)
            getHInstance(),                 // hInstance
            MemorySegment.NULL              // lpParam
        );

        if (hwnd.address() == 0) {
            log.error("CreateWindowExW failed for control: {}", windowClass());
            return;
        }

        log.debug("Control created: class={}, id={}, hwnd={}", windowClass(), controlId, hwnd.address());

        // Apply styling after creation
        applyFont();
    }

    /**
     * Destroy the native control.
     */
    public void destroy() {
        if (hwnd != null && hwnd.address() != 0) {
            Windows_h.DestroyWindow(hwnd);
            hwnd = null;
        }
    }

    /**
     * Dispose this control - destroy native resources.
     */
    @Override
    public void dispose() {
        if (isDisposed()) {
            return;
        }

        // Dispose font only if this widget owns it (not inherited)
        // font field is in WinWidget - only dispose if non-null here
        if (font != null) {
            font.dispose();
            font = null;
        }

        destroy();
        super.dispose();
    }

    /**
     * Set control text.
     */
    public void setText(String newText) {
        this.text = newText;
        if (hwnd != null && hwnd.address() != 0) {
            Arena arena = getArena();
            MemorySegment textSeg = arena.allocateFrom(newText, StandardCharsets.UTF_16LE);
            MemorySegment textZ = arena.allocate(textSeg.byteSize() + 2);
            textZ.copyFrom(textSeg);
            Windows_h.SetWindowTextW(hwnd, textZ);
        }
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

    // ============ Parent container access ============

    /**
     * Get parent as WinContainer (for container-specific operations).
     */
    protected WinContainer getParentContainer() {
        return (WinContainer) parent;
    }

    /**
     * Get the Arena for memory allocation.
     * Walks up the parent hierarchy to find the WinWindow's arena.
     */
    protected Arena getArena() {
        return getParentContainer().getArena();
    }

    /**
     * Get hInstance for window creation.
     * Walks up the parent hierarchy to find the WinWindow's hInstance.
     */
    protected MemorySegment getHInstance() {
        return getParentContainer().getHInstance();
    }

    // ============ Styling application ============

    /**
     * Apply font to the native control.
     * Uses inherited Font object from parent - does NOT create a new Font.
     */
    @Override
    protected void applyFont() {
        if (hwnd == null || hwnd.address() == 0) {
            return;
        }

        // Get effective font (inherited or custom)
        Font effectiveFont = getFont();
        if (effectiveFont != null && effectiveFont.handle() != null) {
            // WM_SETFONT: wParam = hFont, lParam = TRUE (redraw)
            Windows_h.SendMessageW(hwnd, Windows_h.WM_SETFONT(), effectiveFont.handle().address(), 1);
        }
    }

    /**
     * Apply visibility to the native control.
     */
    @Override
    protected void applyVisibility() {
        if (hwnd == null || hwnd.address() == 0) {
            return;
        }
        Windows_h.ShowWindow(hwnd, visible ? Windows_h.SW_SHOW() : Windows_h.SW_HIDE());
    }

    /**
     * Apply enabled state to the native control.
     */
    @Override
    protected void applyEnabled() {
        if (hwnd == null || hwnd.address() == 0) {
            return;
        }
        Windows_h.EnableWindow(hwnd, enabled ? 1 : 0);
    }

    // ============ Accessors ============

    public MemorySegment hwnd() {
        return hwnd;
    }

    public int controlId() {
        return controlId;
    }
}
