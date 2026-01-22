package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.ffm.MSG;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Win32 application lifecycle manager.
 * Handles message loop and window registration.
 */
public class WinApp {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected MemorySegment hInstance;
    protected boolean running;
    protected Arena arena;
    protected Map<Long, WinWindow> windows = new HashMap<>();

    public WinApp() {
        arena = Arena.ofShared();
        hInstance = Windows_h.GetModuleHandleW(MemorySegment.NULL);
        log.debug("WinApp created, hInstance={}", hInstance);
    }

    /**
     * Register a window for message dispatch.
     */
    public void registerWindow(WinWindow window) {
        long hwndValue = window.hwnd.address();
        windows.put(hwndValue, window);
        log.debug("Registered window hwnd={}", hwndValue);
    }

    /**
     * Unregister a window.
     */
    public void unregisterWindow(WinWindow window) {
        long hwndValue = window.hwnd.address();
        windows.remove(hwndValue);
        log.debug("Unregistered window hwnd={}", hwndValue);

        if (windows.isEmpty()) {
            quit();
        }
    }

    /**
     * Run the message loop.
     */
    public void run() {
        log.debug("Starting message loop");
        running = true;

        MemorySegment msg = arena.allocate(MSG.layout());

        while (running) {
            int result = Windows_h.GetMessageW(msg, MemorySegment.NULL, 0, 0);

            if (result == 0) {
                // WM_QUIT received
                log.debug("WM_QUIT received");
                break;
            } else if (result == -1) {
                // Error
                log.error("GetMessageW error");
                break;
            }

            Windows_h.TranslateMessage(msg);
            Windows_h.DispatchMessageW(msg);
        }

        log.debug("Message loop ended");
    }

    /**
     * Post quit message to end the message loop.
     */
    public void quit() {
        log.debug("Posting quit message");
        running = false;
        Windows_h.PostQuitMessage(0);
    }

    public MemorySegment hInstance() {
        return hInstance;
    }

    public Arena arena() {
        return arena;
    }
}
