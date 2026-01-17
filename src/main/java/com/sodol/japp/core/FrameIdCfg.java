package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.Objects;

/**
 * Persistence-friendly representation of a frame's identity.
 *
 * <p>Stores class references as fully qualified class name strings
 * for JSON serialization. Use {@link #from(ContentFrame)} to create
 * from a runtime frame.
 *
 * <p>Fields:
 * <ul>
 *   <li>subappClass - the owning subapp's class name</li>
 *   <li>frameClass - the frame's class name</li>
 *   <li>id - distinguishing string (null for singletons, file path for file-based, etc.)</li>
 * </ul>
 */
public class FrameIdCfg implements DS_Cfg {

    @DS_ORM protected String subappClass = "";
    @DS_ORM protected String frameClass = "";
    @DS_ORM protected String id = "";

    public FrameIdCfg() {
    }

    /**
     * Create a FrameIdCfg from a ContentFrame.
     * Captures the frame's identity for persistence.
     *
     * @param frame The frame to capture identity from
     * @return A new FrameIdCfg representing the frame
     */
    public static FrameIdCfg from(ContentFrame frame) {
        FrameIdCfg cfg = new FrameIdCfg();
        cfg.subappClass = frame.getOwnerSubapp().getClass().getName();
        cfg.frameClass = frame.getClass().getName();
        cfg.id = frame.getPersistenceSuffix();  // may be null for singletons
        return cfg;
    }

    public String getSubappClass() {
        return subappClass;
    }

    public String getFrameClass() {
        return frameClass;
    }

    public String getId() {
        return id;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FrameIdCfg that = (FrameIdCfg) o;
        return Objects.equals(subappClass, that.subappClass)
            && Objects.equals(frameClass, that.frameClass)
            && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subappClass, frameClass, id);
    }

    @Override
    public String toString() {
        return subappClass + "/" + frameClass + ":" + id;
    }
}
