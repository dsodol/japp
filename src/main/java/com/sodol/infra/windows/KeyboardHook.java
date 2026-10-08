package com.sodol.infra.windows;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.IntConsumer;

/**
 * Low-level keyboard hook for intercepting keys before Windows processes them.
 * Used to capture keys like Caps Lock for custom purposes without triggering
 * the system-level toggle.
 *
 * <p>Usage:
 * <pre>
 *   KeyboardHook hook = new KeyboardHook(display,
 *       () -> System.out.println("Caps Lock pressed"),
 *       () -> System.out.println("Caps Lock released"));
 *   hook.install();
 *   // ... later ...
 *   hook.uninstall();
 * </pre>
 *
 * <p>The hook intercepts VK_CAPITAL (Caps Lock) and swallows it, preventing
 * Windows from toggling the Caps Lock state. The provided callbacks are
 * invoked via Display.asyncExec() to ensure SWT thread safety.
 *
 * <p>Alternatively, constructed with a {@link KeyListener}, the hook passes every key
 * event to the listener, which decides whether to swallow it.
 */
public class KeyboardHook {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Receives every key event while the hook is installed. Runs inside the hook on the
     * thread that installed it: keep it fast and defer real work with asyncExec.
     */
    @FunctionalInterface
    public interface KeyListener {
        /**
         * @param vkCode    virtual key code (modifiers are sided: VK_LMENU, VK_RCONTROL, ...)
         * @param down      true for WM_KEYDOWN/WM_SYSKEYDOWN, false for key-up
         * @param extraInfo dwExtraInfo of the event (tag of injected input, usually 0)
         * @return true to swallow the event
         */
        boolean onKey(int vkCode, boolean down, long extraInfo);
    }

    private final Display display;
    private final IntConsumer onCapsLockPressed;
    private final IntConsumer onCapsLockReleased;
    private final KeyListener keyListener;

    private MemorySegment hookHandle = MemorySegment.NULL;
    private MemorySegment upcallStub;
    private Arena stubArena;
    private int capturedModifierState;

    /**
     * Create a keyboard hook for Caps Lock interception.
     *
     * @param display            SWT Display for asyncExec callbacks
     * @param onCapsLockPressed  Called when Caps Lock is pressed (via asyncExec), receives SWT stateMask
     * @param onCapsLockReleased Called when Caps Lock is released (via asyncExec), receives SWT stateMask
     */
    public KeyboardHook(Display display, IntConsumer onCapsLockPressed, IntConsumer onCapsLockReleased) {
        this.display = display;
        this.onCapsLockPressed = onCapsLockPressed;
        this.onCapsLockReleased = onCapsLockReleased;
        this.keyListener = null;
    }

    /**
     * Create a keyboard hook that passes every key event to a listener.
     *
     * @param display     SWT Display
     * @param keyListener Called for each key event inside the hook; returns true to swallow it
     */
    public KeyboardHook(Display display, KeyListener keyListener) {
        this.display = display;
        this.onCapsLockPressed = null;
        this.onCapsLockReleased = null;
        this.keyListener = keyListener;
    }

    /**
     * Install the low-level keyboard hook.
     * Must be called from the SWT display thread (the thread with the message pump).
     *
     * @return true if hook was installed successfully
     */
    public boolean install() {
        if (hookHandle.address() != 0) {
            //log.trace("Hook already installed");
            return true;
        }

        try {
            // Create upcall stub for the hook callback
            // Using a global arena so the stub survives until we explicitly uninstall
            stubArena = Arena.ofShared();

            MethodHandle hookMethod = MethodHandles.lookup().bind(
                    this,
                    "hookProc",
                    MethodType.methodType(long.class, int.class, long.class, long.class)
            );

            upcallStub = User32.getLinker().upcallStub(
                    hookMethod,
                    User32.LOW_LEVEL_KEYBOARD_PROC,
                    stubArena
            );

            // Install the hook
            hookHandle = User32.SetWindowsHookEx(User32.WH_KEYBOARD_LL, upcallStub);

            if (hookHandle.address() == 0) {
                log.error("Failed to install keyboard hook");
                stubArena.close();
                stubArena = null;
                upcallStub = null;
                return false;
            }

            //log.trace("Keyboard hook installed: 0x{}", Long.toHexString(hookHandle.address()));
            return true;

        } catch (Throwable t) {
            log.error("Failed to install keyboard hook", t);
            if (stubArena != null) {
                stubArena.close();
                stubArena = null;
            }
            return false;
        }
    }

    /**
     * Uninstall the keyboard hook.
     */
    public void uninstall() {
        if (hookHandle.address() == 0) {
            return;
        }

        boolean success = User32.UnhookWindowsHookEx(hookHandle);
        //log.trace("Keyboard hook uninstalled: {}", success);

        hookHandle = MemorySegment.NULL;

        if (stubArena != null) {
            stubArena.close();
            stubArena = null;
        }
        upcallStub = null;
    }

    /**
     * Check if the hook is currently installed.
     */
    public boolean isInstalled() {
        return hookHandle.address() != 0;
    }

    /**
     * Low-level keyboard hook callback.
     * Called by Windows for every keyboard event while installed.
     *
     * @param nCode  Hook code (if < 0, must call CallNextHookEx)
     * @param wParam Message type (WM_KEYDOWN, WM_KEYUP, etc.)
     * @param lParam Pointer to KBDLLHOOKSTRUCT
     * @return 1 to swallow the key, or result from CallNextHookEx to pass it on
     */
    @SuppressWarnings("unused")  // Called via upcall from native code
    private long hookProc(int nCode, long wParam, long lParam) {
        if (nCode >= 0 && keyListener != null) {
            // An exception escaping an upcall terminates the JVM: contain it here
            try {
                int vkCode = User32.GetVkCodeFromKBDLLHOOKSTRUCT(lParam);
                boolean down = wParam == User32.WM_KEYDOWN || wParam == User32.WM_SYSKEYDOWN;
                long extraInfo = User32.GetExtraInfoFromKBDLLHOOKSTRUCT(lParam);
                if (keyListener.onKey(vkCode, down, extraInfo)) {
                    return 1;  // Swallow the key
                }
            } catch (Throwable t) {
                log.error("Key listener failed", t);
            }
        } else if (nCode >= 0) {
            int vkCode = User32.GetVkCodeFromKBDLLHOOKSTRUCT(lParam);

            if (vkCode == User32.VK_CAPITAL) {
                capturedModifierState = buildStateMask();
                if (wParam == User32.WM_KEYDOWN || wParam == User32.WM_SYSKEYDOWN) {
                    //log.trace("Caps Lock pressed - intercepted (modifiers: {})", capturedModifierState);
                    if (onCapsLockPressed != null) {
                        display.asyncExec(this::fireCapsLockPressed);
                    }
                } else if (wParam == User32.WM_KEYUP || wParam == User32.WM_SYSKEYUP) {
                    //log.trace("Caps Lock released - intercepted (modifiers: {})", capturedModifierState);
                    if (onCapsLockReleased != null) {
                        display.asyncExec(this::fireCapsLockReleased);
                    }
                }
                return 1;  // Swallow the key - Windows won't toggle Caps Lock state
            }
        }

        // Pass all other keys to the next hook
        return User32.CallNextHookEx(hookHandle, nCode, wParam, lParam);
    }

    private void fireCapsLockPressed() {
        onCapsLockPressed.accept(capturedModifierState);
    }

    private void fireCapsLockReleased() {
        onCapsLockReleased.accept(capturedModifierState);
    }

    /**
     * Query current modifier key state from Windows and return as SWT-compatible stateMask.
     */
    private static int buildStateMask() {
        int mask = 0;
        if ((User32.GetKeyState(User32.VK_SHIFT) & 0x8000) != 0) mask |= SWT.SHIFT;
        if ((User32.GetKeyState(User32.VK_CONTROL) & 0x8000) != 0) mask |= SWT.CTRL;
        if ((User32.GetKeyState(User32.VK_MENU) & 0x8000) != 0) mask |= SWT.ALT;
        return mask;
    }
}
