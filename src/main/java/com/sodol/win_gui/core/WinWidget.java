package com.sodol.win_gui.core;

import java.lang.invoke.MethodHandles;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.ffm.Windows_h;

/**
 * Abstract base class for all win_gui widgets.
 * Provides styling (colors, fonts) via parent-child inheritance and lifecycle management.
 *
 * Styling inheritance model:
 * - WinWindow (root) queries system defaults ONCE and stores them
 * - All children inherit from their parent unless explicitly overridden
 * - Setting a value (e.g., setBackground) overrides inheritance for that widget
 */
public abstract class WinWidget {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Parent widget for inheritance
    protected WinWidget parent;

    // Instance styling - null means "inherit from parent"
    protected Integer background = null;
    protected Integer foreground = null;
    protected FontData fontData = null;
    protected Font font = null;  // Font object - null means inherit from parent

    // State
    protected boolean disposed = false;
    protected boolean visible = true;
    protected boolean enabled = true;

    /**
     * Constructor - no initialization needed, values inherited from parent.
     */
    protected WinWidget() {
    }

    // ============ System default queries (used only by WinWindow) ============

    /**
     * Get system background color (COLOR_BTNFACE) as RGB.
     */
    public static int getSystemBackground() {
        int colorRef = Windows_h.GetSysColor(Windows_h.COLOR_BTNFACE());
        return colorRefToRgb(colorRef);
    }

    /**
     * Get system foreground/text color (COLOR_WINDOWTEXT) as RGB.
     */
    public static int getSystemForeground() {
        int colorRef = Windows_h.GetSysColor(Windows_h.COLOR_WINDOWTEXT());
        return colorRefToRgb(colorRef);
    }

    /**
     * Get system default font data.
     * Returns FontData for the default GUI font (typically Segoe UI 9pt on Windows 10+).
     */
    public static FontData getSystemFontData() {
        // Windows default GUI font is typically Segoe UI 9pt
        // We could query NONCLIENTMETRICS for exact values, but this is simpler
        return new FontData("Segoe UI", 9);
    }

    // ============ Lifecycle ============

    /**
     * Dispose this widget and release resources.
     * Subclasses should override to release native resources, then call super.dispose().
     */
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        log.trace("Widget disposed: {}", this.getClass().getSimpleName());
    }

    /**
     * Check if this widget has been disposed.
     */
    public boolean isDisposed() {
        return disposed;
    }

    // ============ Styling setters ============

    /**
     * Set background color as RGB int (0x00RRGGBB format).
     */
    public void setBackground(int rgb) {
        this.background = rgb;
        applyColors();
    }

    /**
     * Set foreground color as RGB int (0x00RRGGBB format).
     */
    public void setForeground(int rgb) {
        this.foreground = rgb;
        applyColors();
    }

    /**
     * Set font data. Pass null to revert to inheriting from parent.
     */
    public void setFontData(FontData fontData) {
        this.fontData = fontData;
        applyFont();
    }

    // ============ Styling getters (with parent inheritance) ============

    /**
     * Get background color. Returns custom value if set, otherwise from parent.
     */
    public int getBackground() {
        if (background != null) {
            return background;
        }
        return parent.getBackground();
    }

    /**
     * Get foreground color. Returns custom value if set, otherwise from parent.
     */
    public int getForeground() {
        if (foreground != null) {
            return foreground;
        }
        return parent.getForeground();
    }

    /**
     * Get font data. Returns custom value if set, otherwise from parent.
     */
    public FontData getFontData() {
        if (fontData != null) {
            return fontData;
        }
        return parent.getFontData();
    }

    /**
     * Get font object. Returns custom font if set, otherwise inherits from parent.
     * Children share the parent's Font object - no new Font is created.
     */
    public Font getFont() {
        if (font != null) {
            return font;
        }
        return parent.getFont();
    }

    // ============ Parent ============

    public WinWidget getParent() {
        return parent;
    }

    // ============ Visibility/enabled ============

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        applyVisibility();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        applyEnabled();
    }

    // ============ Apply methods (override in subclasses) ============

    /**
     * Apply color changes to native widget. Override in WinControl.
     */
    protected void applyColors() {
        // Base implementation does nothing - no native handle yet
    }

    /**
     * Apply font changes to native widget. Override in WinControl.
     */
    protected void applyFont() {
        // Base implementation does nothing - no native handle yet
    }

    /**
     * Apply visibility changes to native widget. Override in WinControl.
     */
    protected void applyVisibility() {
        // Base implementation does nothing - no native handle yet
    }

    /**
     * Apply enabled state to native widget. Override in WinControl.
     */
    protected void applyEnabled() {
        // Base implementation does nothing - no native handle yet
    }

    // ============ Color conversion utilities ============

    /**
     * Convert RGB int (0x00RRGGBB) to Win32 COLORREF (0x00BBGGRR).
     */
    protected static int rgbToColorRef(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (b << 16) | (g << 8) | r;
    }

    /**
     * Convert Win32 COLORREF (0x00BBGGRR) to RGB int (0x00RRGGBB).
     */
    protected static int colorRefToRgb(int colorRef) {
        int b = (colorRef >> 16) & 0xFF;
        int g = (colorRef >> 8) & 0xFF;
        int r = colorRef & 0xFF;
        return (r << 16) | (g << 8) | b;
    }
}
