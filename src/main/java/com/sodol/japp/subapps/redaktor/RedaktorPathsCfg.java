package com.sodol.japp.subapps.redaktor;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * How Redaktor's tools see the file roots.
 * <ul>
 *   <li>REAL: real filesystem paths, set up exactly as an HR session. The working directory
 *       root is the default for relative paths and for tools' 'path'.</li>
 *   <li>VIRTUAL: /alias paths; clients never see real paths.</li>
 * </ul>
 */
public class RedaktorPathsCfg implements DS_Cfg {

    public enum PathMode { VIRTUAL, REAL }

    @DS_ORM
    @DS_Label("Path mode")
    protected PathMode pathMode = PathMode.VIRTUAL;

    @DS_ORM
    @DS_Label("Working directory (file root alias; real paths only)")
    protected String workingRoot = "";

    public PathMode getPathMode() { return pathMode; }

    public String getWorkingRoot() { return workingRoot; }
}
