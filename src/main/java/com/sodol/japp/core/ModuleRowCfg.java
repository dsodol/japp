package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

import java.nio.file.Path;

/**
 * One external module, as configured under Options &gt; Modules.
 *
 * <p>A module lives in its own directory and is compiled to its own directory. {@code moduleDir}
 * holds its {@code module.json} manifest and its resources; {@code classesDir} holds its classes
 * and nothing else — japp classes come from the application at runtime.
 */
public class ModuleRowCfg implements DS_Cfg {

    @DS_ORM @DS_Key
    String id = "";

    @DS_ORM
    Path moduleDir;

    @DS_ORM
    Path classesDir;

    @DS_ORM
    boolean enabled = false;

    @DS_ORM
    String description = "";

    public ModuleRowCfg() {
    }

    public ModuleRowCfg(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Path getModuleDir() {
        return moduleDir;
    }

    public void setModuleDir(Path moduleDir) {
        this.moduleDir = moduleDir;
    }

    public Path getClassesDir() {
        return classesDir;
    }

    public void setClassesDir(Path classesDir) {
        this.classesDir = classesDir;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return id + " [" + moduleDir + "]";
    }
}
