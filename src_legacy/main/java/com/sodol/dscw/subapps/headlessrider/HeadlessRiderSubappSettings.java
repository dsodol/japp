package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for HeadlessRiderSubapp.
 */
public class HeadlessRiderSubappSettings implements DS_SingleRowSettings {

    /** Default panel for new instances. */
    protected String defaultPanel = PanelName.CENTER_LEFT.name();

    /** Chat font family. */
    protected String fontFamily = "Segoe UI";

    /** Chat font size. */
    protected int fontSize = 12;

    /** Chat font bold. */
    protected boolean fontBold = false;

    /** Chat font italic. */
    protected boolean fontItalic = false;

    // Getters and setters

    public String getDefaultPanel() { return defaultPanel; }
    public void setDefaultPanel(String panel) { this.defaultPanel = panel; }

    public String getFontFamily() { return fontFamily; }
    public void setFontFamily(String family) { this.fontFamily = family; }

    public int getFontSize() { return fontSize; }
    public void setFontSize(int size) { this.fontSize = size; }

    public boolean isFontBold() { return fontBold; }
    public void setFontBold(boolean bold) { this.fontBold = bold; }

    public boolean isFontItalic() { return fontItalic; }
    public void setFontItalic(boolean italic) { this.fontItalic = italic; }
}
