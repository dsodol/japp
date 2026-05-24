package com.sodol.japp.subapps.file_viewer;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * One row in the FileViewer's configurable extension list:
 * an extension (with leading dot, lowercase) and whether the
 * FileViewer opens it on double-click.
 */
public class ExtensionRowCfg implements DS_Cfg {

    @DS_ORM @DS_Key private String extension = "";
    @DS_ORM private boolean enabled = true;

    public ExtensionRowCfg() {}

    public ExtensionRowCfg(String extension, boolean enabled) {
        this.extension = extension;
        this.enabled = enabled;
    }

    public String getExtension() {
        return extension;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
