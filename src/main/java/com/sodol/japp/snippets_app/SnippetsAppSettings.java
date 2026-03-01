package com.sodol.japp.snippets_app;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

/**
 * Persisted UI settings for SnippetsApp.
 * Column widths for the snippet ListView.
 */
public class SnippetsAppSettings implements DS_SingleRowCfg {

    @DS_ORM protected int contentColumnWidth = 300;
    @DS_ORM protected int titleColumnWidth = 100;

    public int getContentColumnWidth() { return contentColumnWidth; }
    public void setContentColumnWidth(int w) { this.contentColumnWidth = w; }

    public int getTitleColumnWidth() { return titleColumnWidth; }
    public void setTitleColumnWidth(int w) { this.titleColumnWidth = w; }
}
