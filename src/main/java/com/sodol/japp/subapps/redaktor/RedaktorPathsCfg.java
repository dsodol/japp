package com.sodol.japp.subapps.redaktor;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * How Redaktor's tools see the file roots. Edited in Options through {@link RedaktorPathsCfgUI}.
 * <ul>
 *   <li>REAL: real filesystem paths, handled exactly as in an HR session. If a default root
 *       is chosen, relative paths and tools' missing 'path' resolve against it; with none,
 *       clients use absolute paths only.</li>
 *   <li>VIRTUAL: /alias paths; clients never see real paths.</li>
 * </ul>
 */
public class RedaktorPathsCfg implements DS_Cfg {

    public enum PathMode { VIRTUAL, REAL }

    @DS_ORM
    protected PathMode pathMode = PathMode.VIRTUAL;

    /** Alias of the file root used as default in REAL mode; empty for none. */
    @DS_ORM
    protected String defaultRoot = "";

    public PathMode getPathMode() { return pathMode; }
    public void setPathMode(PathMode pathMode) { this.pathMode = pathMode; }

    public String getDefaultRoot() { return defaultRoot; }
    public void setDefaultRoot(String defaultRoot) { this.defaultRoot = defaultRoot == null ? "" : defaultRoot; }
}
