package com.sodol.japp.subapps.file_viewer;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Settings for FileViewerSubapp.
 *
 * <p>openExtensions is a configurable list mapping a file extension (with
 * leading dot, lowercase) to whether the FileViewer opens it on double-click.
 * Known types are seeded on. Turning an extension off lets another subapp own
 * that type (e.g. the TinyMCE editor for .html). Extensions not present in the
 * list keep opening as before (FileViewer is the fallback opener).
 */
public class FileViewerSubappSettings implements DS_SingleRowCfg {

    @DS_ORM(elementClass = ExtensionRowCfg.class)
    private Map<String, ExtensionRowCfg> openExtensions = defaultExtensions();

    private static Map<String, ExtensionRowCfg> defaultExtensions() {
        Map<String, ExtensionRowCfg> m = new LinkedHashMap<>();
        for (String ext : new String[]{".txt", ".html", ".htm", ".java", ".md"}) {
            m.put(ext, new ExtensionRowCfg(ext, true));
        }
        return m;
    }

    public Map<String, ExtensionRowCfg> getOpenExtensions() {
        return openExtensions;
    }

    /**
     * Whether the FileViewer should open this extension. Extensions not present
     * in the list are treated as enabled (FileViewer is the fallback opener).
     */
    public boolean isOpenEnabled(String ext) {
        ExtensionRowCfg row = openExtensions.get(ext);
        return row == null || row.isEnabled();
    }
}
