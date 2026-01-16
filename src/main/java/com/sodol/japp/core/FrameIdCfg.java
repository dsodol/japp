package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.Objects;

/**
 * Persistence-friendly representation of {@link FrameId}.
 *
 * <p>Stores class references as fully qualified class name strings
 * for JSON serialization. Use {@link #fromFrameId(FrameId)} to populate
 * from a runtime FrameId, and {@link #toFrameId()} to reconstruct.
 */
public class FrameIdCfg implements DS_Cfg {

    @DS_ORM protected String subappClass = "";
    @DS_ORM protected String frameClass = "";
    @DS_ORM protected String suffix = "";

    public FrameIdCfg() {
    }

    public void fromFrameId(FrameId id) {
        this.subappClass = id.getSubappClass().getName();
        this.frameClass = id.getFrameClass().getName();
        this.suffix = id.getSuffix();
    }

    @SuppressWarnings("unchecked")
    public FrameId toFrameId() {
        return FrameId.of(
            (Class<? extends Subapp>) loadClass(subappClass),
            (Class<? extends ContentFrame>) loadClass(frameClass),
            suffix
        );
    }

    private static Class<?> loadClass(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Unknown class: " + fqcn, e);
        }
    }

    public String getSubappClass() {
        return subappClass;
    }

    public String getFrameClass() {
        return frameClass;
    }

    public String getSuffix() {
        return suffix;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FrameIdCfg that = (FrameIdCfg) o;
        return Objects.equals(subappClass, that.subappClass)
            && Objects.equals(frameClass, that.frameClass)
            && Objects.equals(suffix, that.suffix);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subappClass, frameClass, suffix);
    }

    @Override
    public String toString() {
        return subappClass + "/" + frameClass + ":" + suffix;
    }

    public static FrameIdCfg createFromFrameId(FrameId frameId) {
        FrameIdCfg frameIdCfg = new FrameIdCfg();
        frameIdCfg.subappClass = frameId.subappClass.getName();
        frameIdCfg.frameClass = frameId.frameClass.getName();
        frameIdCfg.suffix = frameId.suffix;
        return frameIdCfg;
    }

}
