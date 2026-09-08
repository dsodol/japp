package com.sodol.japp.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * One frame's reference to a permanent {@link FileSet}.
 *
 * <p>A frame stores which sets it uses, never a copy of their contents: editing a set in the
 * library is then enough to change every frame that chose it.
 *
 * <p>This wrapper exists for the same reason as {@link TrackedFileCfg} — the ORM cannot persist a
 * bare {@code List<String>}, so the id travels as a one-field row.
 */
public class FileSetRefCfg implements DS_Cfg {

    @DS_ORM protected String setId = "";

    /** Required by the ORM, which instantiates rows reflectively before loading them. */
    public FileSetRefCfg() {
    }

    public FileSetRefCfg(String setId) {
        this.setId = setId;
    }

    public String getSetId() {
        return setId == null ? "" : setId;
    }

    @Override
    public String toString() {
        return getSetId();
    }
}
