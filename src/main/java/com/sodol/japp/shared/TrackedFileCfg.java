package com.sodol.japp.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * One entry in a frame's tracked-files list.
 *
 * <p>This exists only because the ORM cannot persist a bare {@code List<String>}:
 * {@code AppCfgJson.saveIterableField} casts every element to {@link DS_Cfg} before calling
 * {@code saveToNode()}, and {@code loadCollectionField} demands an
 * {@code @DS_ORM(elementClass = ...)} whose type is bounded by {@code DS_Cfg}. Wrapping the path
 * in a one-field row satisfies both without touching the ORM.
 *
 * <p>No {@code @DS_Key} is needed: only Set and Map fields require one, and the tracked list is
 * a List.
 */
public class TrackedFileCfg implements DS_Cfg {

    @DS_ORM protected String path = "";

    /** Required by the ORM, which instantiates rows reflectively before loading them. */
    public TrackedFileCfg() {
    }

    public TrackedFileCfg(String path) {
        this.path = path;
    }

    public String getPath() {
        return path;
    }

    @Override
    public String toString() {
        return path;
    }
}
