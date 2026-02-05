package com.sodol.japp.subapps.default_subapp;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.lang.invoke.MethodHandles;

public class TypeSimFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int COLOR_TYPED = GDI32.RGB(60, 160, 60);
    private static final int COLOR_CURRENT = GDI32.RGB(220, 40, 40);
    private static final int COLOR_PENDING = GDI32.RGB(80, 80, 80);
    private static final int COLOR_BG = GDI32.RGB(255, 255, 255);

    private DS_Canvas canvas;
    private Robot robot;
    private FontStyle fontStyle;

    private String text = "Hello, World!";
    private int typingIndex = -1;
    private boolean typing = false;
    private int delayMs = 50;

    public TypeSimFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public void createContent() {
        setLayout(new FillLayout());

        FontDataCfg fontCfg = getApp().getAppFontDataCfg();
        fontStyle = new FontStyle(fontCfg.getName(), fontCfg.getHeight());

        canvas = new DS_Canvas(this, SWT.NO_FOCUS, fontStyle, getApp().getDpiScaleX(), getApp().getDpiScaleY()) {
            @Override
            public void paint() {
                paintCanvas();
            }
        };

        canvas.addListener(SWT.MouseDown, e -> startTyping());

        try {
            robot = new Robot();
        } catch (AWTException e) {
            log.error("Failed to create Robot", e);
        }
    }

    private void paintCanvas() {
        canvas.fillBackground(COLOR_BG);

        IFontRef fontRef = canvas.getOrCreateFontRef(fontStyle);
        int x = 10;
        int y = 10;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int color;
            if (typingIndex < 0) {
                color = COLOR_PENDING;
            } else if (i < typingIndex) {
                color = COLOR_TYPED;
            } else if (i == typingIndex) {
                color = COLOR_CURRENT;
            } else {
                color = COLOR_PENDING;
            }
            canvas.drawChar(x, y, c, color, fontRef);
            x += fontRef.getTextWidth(String.valueOf(c));
        }
    }

    private void startTyping() {
        if (typing) return;
        if (robot == null) {
            log.warn("Robot not available");
            return;
        }

        //log.trace("Starting typing simulation: \"{}\"", text);
        typing = true;
        typingIndex = 0;
        canvas.redraw();
        getDisplay().timerExec(delayMs, this::typeNextChar);
    }

    private void typeNextChar() {
        if (isDisposed()) return;

        if (typingIndex >= text.length()) {
            //log.trace("Typing simulation complete");
            typing = false;
            typingIndex = -1;
            canvas.redraw();
            return;
        }

        char c = text.charAt(typingIndex);
        //log.trace("Typing char [{}]: '{}'", typingIndex, c);
        typeChar(c);

        typingIndex++;
        canvas.redraw();
        getDisplay().timerExec(delayMs, this::typeNextChar);
    }

    private void typeChar(char c) {
        if (Character.isUpperCase(c)) {
            robot.keyPress(KeyEvent.VK_SHIFT);
            robot.keyPress(KeyEvent.VK_A + (c - 'A'));
            robot.keyRelease(KeyEvent.VK_A + (c - 'A'));
            robot.keyRelease(KeyEvent.VK_SHIFT);
        } else if (Character.isLowerCase(c)) {
            int vk = KeyEvent.VK_A + (c - 'a');
            robot.keyPress(vk);
            robot.keyRelease(vk);
        } else if (Character.isDigit(c)) {
            int vk = KeyEvent.VK_0 + (c - '0');
            robot.keyPress(vk);
            robot.keyRelease(vk);
        } else {
            typeSpecialChar(c);
        }
    }

    private void typeSpecialChar(char c) {
        switch (c) {
            case ' ' -> pressAndRelease(KeyEvent.VK_SPACE);
            case ',' -> pressAndRelease(KeyEvent.VK_COMMA);
            case '.' -> pressAndRelease(KeyEvent.VK_PERIOD);
            case '!' -> shiftPressAndRelease(KeyEvent.VK_1);
            case '?' -> shiftPressAndRelease(KeyEvent.VK_SLASH);
            case '\n' -> pressAndRelease(KeyEvent.VK_ENTER);
            case '\t' -> pressAndRelease(KeyEvent.VK_TAB);
            case '-' -> pressAndRelease(KeyEvent.VK_MINUS);
            case '=' -> pressAndRelease(KeyEvent.VK_EQUALS);
            case ';' -> pressAndRelease(KeyEvent.VK_SEMICOLON);
            case ':' -> shiftPressAndRelease(KeyEvent.VK_SEMICOLON);
            case '\'' -> pressAndRelease(KeyEvent.VK_QUOTE);
            case '"' -> shiftPressAndRelease(KeyEvent.VK_QUOTE);
            case '/' -> pressAndRelease(KeyEvent.VK_SLASH);
            case '(' -> shiftPressAndRelease(KeyEvent.VK_9);
            case ')' -> shiftPressAndRelease(KeyEvent.VK_0);
            default -> log.warn("Unsupported character: '{}' (0x{}) — skipping", c, Integer.toHexString(c));
        }
    }

    private void pressAndRelease(int vk) {
        robot.keyPress(vk);
        robot.keyRelease(vk);
    }

    private void shiftPressAndRelease(int vk) {
        robot.keyPress(KeyEvent.VK_SHIFT);
        robot.keyPress(vk);
        robot.keyRelease(vk);
        robot.keyRelease(KeyEvent.VK_SHIFT);
    }

    @Override
    public String getTitle() {
        return "Type Sim";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.BOTTOM;
    }
}
