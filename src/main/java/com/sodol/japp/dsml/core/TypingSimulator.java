package com.sodol.japp.dsml.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;

import java.util.function.Consumer;

/**
 * Simulates typing by generating SWT keyboard events at timed intervals.
 */
public class TypingSimulator {

    private static final int DELAY_MS = 20;
    private static final char SHIFT_ENTER_MARKER = '\u001E';

/*
    private static final String DEMO_TEXT =
        "Hello World\n" +
        "Привет мир\n" +
        "Line with soft break\u001E" +
        "continues here";
*/

    private static final String DEMO_TEXT =
            "Орион\u001E" +
                    "Книга II\u001E" +
                    "Элективная логика";

    private final Display display;
    private final Consumer<Event> eventHandler;
    private final String text;
    private int index = 0;

    private TypingSimulator(Display display, Consumer<Event> eventHandler, String text) {
        this.display = display;
        this.eventHandler = eventHandler;
        this.text = text;
    }

    /**
     * Start typing the demo text (English, Russian, Enter, Shift+Enter).
     */
    public static void startDemo(Display display, Consumer<Event> eventHandler) {
        new TypingSimulator(display, eventHandler, DEMO_TEXT).run();
    }

    private void run() {
        display.timerExec(DELAY_MS, this::typeNextChar);
    }

    private void typeNextChar() {
        if (display.isDisposed()) return;
        if (index >= text.length()) return;

        char ch = text.charAt(index++);
        Event e = new Event();

        if (ch == '\n') {
            e.keyCode = SWT.CR;
        } else if (ch == SHIFT_ENTER_MARKER) {
            e.keyCode = SWT.CR;
            e.stateMask = SWT.SHIFT;
        } else {
            e.character = ch;
        }

        eventHandler.accept(e);
        display.timerExec(DELAY_MS, this::typeNextChar);
    }
}
