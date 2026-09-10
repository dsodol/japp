package com.sodol.japp.subapps.default_subapp;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Control;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Random;

public class TypeSimFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int COLOR_TYPED = GDI32.RGB(60, 160, 60);
    private static final int COLOR_CURRENT = GDI32.RGB(220, 40, 40);
    private static final int COLOR_PENDING = GDI32.RGB(80, 80, 80);
    private static final int COLOR_BG = GDI32.RGB(255, 255, 255);

    private static final String RANDOM_ROW_LABEL = "[random]";
    private static final int MARGIN_TOP = 10;
    private static final int ROW_PADDING = 4;

    private static final List<String> ITEMS = List.of(
            "Orion Book vol. I",
            "The quick brown fox jumps over the lazy dog.",
            "Hello, World!",
            RANDOM_ROW_LABEL
    );

    private static final String[] RANDOM_WORDS = {
            "the", "be", "to", "of", "and", "a", "in", "that", "have", "I",
            "it", "for", "not", "on", "with", "he", "as", "you", "do", "at",
            "this", "but", "his", "by", "from", "they", "we", "say", "her", "she",
            "or", "an", "will", "my", "one", "all", "would", "there", "their", "what",
            "so", "up", "out", "if", "about", "who", "get", "which", "go", "me",
            "when", "make", "can", "like", "time", "no", "just", "him", "know", "take",
            "people", "into", "year", "your", "good", "some", "could", "them", "see", "other",
            "than", "then", "now", "look", "only", "come", "its", "over", "think", "also",
            "back", "after", "use", "two", "how", "our", "work", "first", "well", "way",
            "even", "new", "want", "because", "any", "these", "give", "day", "most", "us"
    };

    private DS_Canvas canvas;
    private Robot robot;
    private FontStyle fontStyle;
    private Random random = new Random();

    private String text = "";
    private int typingIndex = -1;
    private boolean typing = false;
    private int delayMs = 25;

    private int rowHeight;

    ContentFrame targetFrame;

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

        canvas.addListener(SWT.MouseDown, e -> {
            if (typing) return;
            if (rowHeight <= 0) return;

            // Get physical mouse coordinates using WinAPI
            int mouseY = getPhysicalMouseY();
            if (mouseY < 0) return;

            // Find which row was clicked
            int clickedRow = findClickedRow(mouseY);
            if (clickedRow < 0 || clickedRow >= ITEMS.size()) return;

            // Capture focused control before activation changes
            Control focused = getDisplay().getFocusControl();
            targetFrame = findAncestorFrame(focused);

            String item = ITEMS.get(clickedRow);
            if (item.equals(RANDOM_ROW_LABEL)) {
                text = generateRandomText();
            } else {
                text = item;
            }

            startTyping();
        });
    }

    @Override
    protected void moveTo(DSPanel newPanel) {
        super.moveTo(newPanel);
        if (newPanel.getName() != PanelName.STAGING) {
            ensureRobot();
        }
    }

    /**
     * Creating the Robot initialises the whole AWT toolkit, which costs hundreds of ms at startup.
     * Done on first show instead of at construction; the frame is usually never shown.
     */
    private void ensureRobot() {
        if (robot != null) return;
        try {
            robot = new Robot();
        } catch (AWTException e) {
            log.error("Failed to create Robot", e);
        }
    }

    private void paintCanvas() {
        canvas.fillBackground(COLOR_BG);

        IFontRef fontRef = canvas.getOrCreateFontRef(fontStyle);
        rowHeight = fontRef.getCellHeight() + ROW_PADDING;

        int x = 10;
        int y = MARGIN_TOP;

        for (int row = 0; row < ITEMS.size(); row++) {
            String item = ITEMS.get(row);

            // If currently typing this row, show typing progress
            if (typing && item.equals(RANDOM_ROW_LABEL) && !text.isEmpty()) {
                // For random row while typing, show generated text with progress
                drawTextWithProgress(x, y, text, fontRef);
            } else if (typing && text.equals(item)) {
                // For regular row while typing
                drawTextWithProgress(x, y, item, fontRef);
            } else {
                // Not typing this row - draw normally
                drawText(x, y, item, COLOR_PENDING, fontRef);
            }

            y += rowHeight;
        }
    }

    private void drawText(int x, int y, String str, int color, IFontRef fontRef) {
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            canvas.drawChar(x, y, c, color, fontRef);
            x += fontRef.getTextWidth(String.valueOf(c));
        }
    }

    private void drawTextWithProgress(int x, int y, String str, IFontRef fontRef) {
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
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

    private int getPhysicalMouseY() {
        int[] screenPos = User32.GetPhysicalCursorPos();
        if (screenPos == null) return -1;
        int[] clientPos = User32.ScreenToClient(canvas.handle, screenPos[0], screenPos[1]);
        if (clientPos == null) return -1;
        return clientPos[1];
    }

    private int findClickedRow(int y) {
        if (y < MARGIN_TOP) return -1;
        return (y - MARGIN_TOP) / rowHeight;
    }

    private String generateRandomText() {
        int wordCount = 1 + random.nextInt(10); // 1-10 words
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < wordCount; i++) {
            if (i > 0) sb.append(' ');
            sb.append(RANDOM_WORDS[random.nextInt(RANDOM_WORDS.length)]);
        }
        return sb.toString();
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

            // Re-activate the frame that had focus
            if (targetFrame != null && targetFrame != this) {
                getDisplay().timerExec(delayMs, () -> {
                    getApp().activate(targetFrame);
                });

            }

            return;
        }

        char c = text.charAt(typingIndex);
        //log.trace("Typing char [{}]: '{}'", typingIndex, c);
        typeChar(c);

        typingIndex++;
        canvas.redraw();
        getDisplay().timerExec(delayMs, this::typeNextChar);
    }

    private void typeUnicode(char c) {
        int codePoint = (int) c;
        String hex = Integer.toHexString(codePoint).toUpperCase();

        robot.keyPress(KeyEvent.VK_ALT);
        robot.keyPress(KeyEvent.VK_ADD);  // Numpad plus for hex Unicode input
        robot.keyRelease(KeyEvent.VK_ADD);

        for (int i = 0; i < hex.length(); i++) {
            char h = hex.charAt(i);
            int vk;
            if (h >= '0' && h <= '9') {
                vk = KeyEvent.VK_NUMPAD0 + (h - '0');
            } else {
                vk = KeyEvent.VK_A + (h - 'A');  // A-F for hex
            }
            robot.keyPress(vk);
            robot.keyRelease(vk);
        }
        robot.keyRelease(KeyEvent.VK_ALT);
    }

    private void typeChar(char c) {
        if (c > 127) {
            typeUnicode(c);
            return;
        }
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

    private ContentFrame findAncestorFrame(Control control) {
        while (control != null) {
            if (control instanceof ContentFrame frame) {
                return frame;
            }
            control = control.getParent();
        }
        return null;
    }
}
