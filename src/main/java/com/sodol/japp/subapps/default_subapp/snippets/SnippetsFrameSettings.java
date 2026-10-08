package com.sodol.japp.subapps.default_subapp.snippets;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

/**
 * Settings for SnippetsFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code contentColumnWidth}, {@code shortcutColumnWidth}, {@code titleColumnWidth} — column widths</li>
 * </ul>
 */
public class SnippetsFrameSettings implements DS_SingleRowCfg {

    @DS_ORM protected int contentColumnWidth = 300;
    @DS_ORM protected int shortcutColumnWidth = 80;
    @DS_ORM protected int titleColumnWidth = 100;

    public int getContentColumnWidth() { return contentColumnWidth; }
    public void setContentColumnWidth(int contentColumnWidth) { this.contentColumnWidth = contentColumnWidth; }

    public int getShortcutColumnWidth() { return shortcutColumnWidth; }
    public void setShortcutColumnWidth(int shortcutColumnWidth) { this.shortcutColumnWidth = shortcutColumnWidth; }

    public int getTitleColumnWidth() { return titleColumnWidth; }
    public void setTitleColumnWidth(int titleColumnWidth) { this.titleColumnWidth = titleColumnWidth; }
}
