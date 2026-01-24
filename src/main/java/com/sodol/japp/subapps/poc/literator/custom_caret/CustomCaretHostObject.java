package com.sodol.japp.subapps.poc.literator.custom_caret;

import com.sodol.japp.webview2.DS_HostObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Host object for custom caret editor, exposed to JavaScript as "editor".
 *
 * Handles:
 * - log(level, message) — internal logging
 * - handleClick(x, y) — mouse click at screen coordinates
 * - handleKeyDown(key, keyCode, ctrl, shift, alt) — keyboard input
 */
public class CustomCaretHostObject extends DS_HostObject {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private ClickHandler onClickHandler;
    private KeyDownHandler onKeyDownHandler;

    public CustomCaretHostObject() {
        super("editor");
        addMethod("log", this::bridgeLog);
        addMethod("handleClick", this::bridgeClick);
        addMethod("handleKeyDown", this::bridgeKeyDown);
    }

    // === Typed setters ===

    public void setOnClick(ClickHandler handler) {
        this.onClickHandler = handler;
    }

    public void setOnKeyDown(KeyDownHandler handler) {
        this.onKeyDownHandler = handler;
    }

    // === Bridges ===

    private Object bridgeLog(Object[] args) {
        HostArgs a = new HostArgs(args);
        String level = a.str(0, "TRACE");
        String msg = a.str(1, "");
        switch (level.toUpperCase()) {
            case "ERROR" -> log.error("[JS] {}", msg);
            case "WARN" -> log.warn("[JS] {}", msg);
            case "INFO" -> log.info("[JS] {}", msg);
            case "DEBUG" -> log.debug("[JS] {}", msg);
            default -> log.trace("[JS] {}", msg);
        }
        return null;
    }

    private Object bridgeClick(Object[] args) {
        if (onClickHandler == null) return null;

        HostArgs a = new HostArgs(args);
        int x = a.num(0);
        int y = a.num(1);

        onClickHandler.handle(x, y);
        return null;
    }

    private Object bridgeKeyDown(Object[] args) {
        if (onKeyDownHandler == null) return null;

        HostArgs a = new HostArgs(args);
        String key = a.str(0, "");
        int keyCode = a.num(1);
        boolean ctrl = a.bool(2);
        boolean shift = a.bool(3);
        boolean alt = a.bool(4);

        onKeyDownHandler.handle(key, keyCode, ctrl, shift, alt);
        return null;
    }

    // === Handler interfaces ===

    @FunctionalInterface
    public interface ClickHandler {
        void handle(int x, int y);
    }

    @FunctionalInterface
    public interface KeyDownHandler {
        void handle(String key, int keyCode, boolean ctrl, boolean shift, boolean alt);
    }

    // === HostArgs helper ===

    public static class HostArgs {
        private final Object[] args;

        public HostArgs(Object[] args) {
            this.args = args;
        }

        public String str(int index) {
            return args.length > index && args[index] != null ? args[index].toString() : null;
        }

        public String str(int index, String defaultValue) {
            String s = str(index);
            return s != null ? s : defaultValue;
        }

        public int num(int index) {
            return args.length > index && args[index] instanceof Number n ? n.intValue() : 0;
        }

        public boolean bool(int index) {
            if (args.length <= index) return false;
            Object v = args[index];
            if (v instanceof Boolean b) return b;
            if (v instanceof Number n) return n.intValue() != 0;
            return false;
        }
    }
}
