package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;

/**
 * Font configuration POJO for flattening into parent settings.
 *
 * <p>This is a plain POJO (not DS_Settings) that gets flattened into
 * DefaultSubappSettings table with prefixed columns (e.g., appFont_name,
 * appFont_height, appFont_style).
 */
public class FontSettings {
    @DS_ORM protected String name;
    @DS_ORM protected int height;
    @DS_ORM protected int style;

    /**
     * Default constructor for ORM.
     */
    public FontSettings() {
        this("Segoe UI", 9, 0);
    }

    /**
     * Constructor with values.
     */
    public FontSettings(String name, int height, int style) {
        this.name = name;
        this.height = height;
        this.style = style;
    }

    // Getters/setters
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = height; }

    public int getStyle() { return style; }
    public void setStyle(int style) { this.style = style; }

    // Aliases for compatibility
    public String getFamily() { return name; }
    public void setFamily(String family) { this.name = family; }

    public int getSize() { return height; }
    public void setSize(int size) { this.height = size; }
}
