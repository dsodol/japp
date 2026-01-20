package com.sodol.dscw.subapps.terminal;

/**
 * Terminal color theme.
 */
public class TerminalTheme {
    private final String name;
    private final int background;
    private final int foreground;
    private final int[] ansiColors;

    public static final TerminalTheme DARK = new TerminalTheme(
        "Dark",
        0x000000,  // Black background
        0xFFFFFF,  // White foreground
        new int[] {
            0x000000,  // 0 Black
            0xCD3131,  // 1 Red
            0x0DBC79,  // 2 Green
            0xE5E510,  // 3 Yellow
            0x2472C8,  // 4 Blue
            0xBC3FBC,  // 5 Magenta
            0x11A8CD,  // 6 Cyan
            0xE5E5E5,  // 7 White
            0x666666,  // 8 Bright Black (Gray)
            0xF14C4C,  // 9 Bright Red
            0x23D18B,  // 10 Bright Green
            0xF5F543,  // 11 Bright Yellow
            0x3B8EEA,  // 12 Bright Blue
            0xD670D6,  // 13 Bright Magenta
            0x29B8DB,  // 14 Bright Cyan
            0xFFFFFF   // 15 Bright White
        }
    );

    public static final TerminalTheme LIGHT = new TerminalTheme(
        "Light",
        0xFFFFFF,  // White background
        0x000000,  // Black foreground
        new int[] {
            0x000000,  // 0 Black
            0xC50F1F,  // 1 Red
            0x13A10E,  // 2 Green
            0xC19C00,  // 3 Yellow (darker)
            0x0037DA,  // 4 Blue
            0x881798,  // 5 Magenta
            0x3A96DD,  // 6 Cyan
            0x000000,  // 7 White -> BLACK for light theme (default text)
            0x555555,  // 8 Bright Black
            0xE74856,  // 9 Bright Red
            0x16C60C,  // 10 Bright Green
            0xB59800,  // 11 Bright Yellow (darker for visibility)
            0x3B78FF,  // 12 Bright Blue
            0xB4009E,  // 13 Bright Magenta
            0x00B4B4,  // 14 Bright Cyan (darker)
            0x000000   // 15 Bright White -> BLACK for light theme
        }
    );

    public TerminalTheme(String name, int background, int foreground, int[] ansiColors) {
        this.name = name;
        this.background = background;
        this.foreground = foreground;
        this.ansiColors = ansiColors;
    }

    public String getName() { return name; }
    public int getBackground() { return background; }
    public int getForeground() { return foreground; }
    public int[] getAnsiColors() { return ansiColors; }

    public static TerminalTheme byName(String name) {
        if ("Light".equalsIgnoreCase(name)) return LIGHT;
        return DARK;
    }
}
