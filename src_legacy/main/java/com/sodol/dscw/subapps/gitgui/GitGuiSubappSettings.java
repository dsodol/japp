package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for GitGuiSubapp.
 */
public class GitGuiSubappSettings implements DS_SingleRowSettings {

    /** Pipe-separated list of project paths. */
    @DS_ORM protected String projectPaths = "";

    public String getProjectPaths() { return projectPaths; }
    public void setProjectPaths(String paths) { this.projectPaths = paths; }
}
