package com.sodol.dscw.subapps.defaultsubapp.snippets;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for SnippetsFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code contentColumnWidth}, {@code titleColumnWidth} — column widths</li>
 * </ul>
 */
public class SnippetsFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected int contentColumnWidth = 300;
    @DS_ORM protected int titleColumnWidth = 100;

    public int getContentColumnWidth() { return contentColumnWidth; }
    public void setContentColumnWidth(int contentColumnWidth) { this.contentColumnWidth = contentColumnWidth; }

    public int getTitleColumnWidth() { return titleColumnWidth; }
    public void setTitleColumnWidth(int titleColumnWidth) { this.titleColumnWidth = titleColumnWidth; }
}
