package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SettingsCompositeKey;

import java.util.Map;
import java.util.Objects;

/**
 * Identifies a frame uniquely within the application.
 *
 * <p>Every frame belongs to a subapp and has a frame class.
 * The suffix distinguishes instances (e.g., instance number, file path, "singleton").
 *
 * <h2>Usage</h2>
 * <pre>{@code
 * // Singleton frame
 * FrameId.of(DefaultSubapp.class, LogFrame.class, "singleton")
 *
 * // Numbered instance
 * FrameId.of(ClaudeSubapp.class, ClaudeFrame.class, String.valueOf(instanceNumber))
 *
 * // File-based
 * FrameId.of(TextEditorSubapp.class, TextEditorFrame.class, filePath.toString())
 * }</pre>
 *
 * <h2>ORM Integration</h2>
 * <p>Extends {@link DS_SettingsCompositeKey} for automatic ORM construction.
 * When flattened in a settings POJO, the ORM reconstructs FrameId via the
 * Map constructor without manual {@code constructKeyFromColumns()} overrides.
 */
public class FrameId extends DS_SettingsCompositeKey {

    @DS_ORM protected final Class<? extends Subapp> subappClass;
    @DS_ORM protected final Class<? extends ContentFrame> frameClass;
    @DS_ORM protected final String suffix;

    /**
     * ORM constructor.
     *
     * <p>Called by the ORM when loading flattened FrameId fields.
     * Map keys are field names with column prefix stripped:
     * {@code subappClass}, {@code frameClass}, {@code suffix}.
     *
     * @param values Map of field name to database value
     */
    @SuppressWarnings("unchecked")
    public FrameId(Map<String, Object> values) {
        super(values);
        this.subappClass = (Class<? extends Subapp>) loadClass((String) values.get("subappClass"));
        this.frameClass = (Class<? extends ContentFrame>) loadClass((String) values.get("frameClass"));
        this.suffix = (String) values.get("suffix");
    }

    /**
     * Application constructor.
     */
    private FrameId(Class<? extends Subapp> subappClass,
                    Class<? extends ContentFrame> frameClass,
                    String suffix) {
        super();
        this.subappClass = Objects.requireNonNull(subappClass, "subappClass");
        this.frameClass = Objects.requireNonNull(frameClass, "frameClass");
        this.suffix = Objects.requireNonNull(suffix, "suffix");
    }

    /**
     * Create a FrameId with explicit components.
     */
    public static FrameId of(Class<? extends Subapp> subappClass,
                             Class<? extends ContentFrame> frameClass,
                             String suffix) {
        return new FrameId(subappClass, frameClass, suffix);
    }

    public Class<? extends Subapp> getSubappClass() {
        return subappClass;
    }

    public Class<? extends ContentFrame> getFrameClass() {
        return frameClass;
    }

    public String getSuffix() {
        return suffix;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FrameId frameId = (FrameId) o;
        return subappClass.equals(frameId.subappClass)
            && frameClass.equals(frameId.frameClass)
            && suffix.equals(frameId.suffix);
    }

    @Override
    public int hashCode() {
        return Objects.hash(subappClass, frameClass, suffix);
    }

    @Override
    public String toString() {
        // For logging only, not identification
        return subappClass.getSimpleName() + "/" + frameClass.getSimpleName() + ":" + suffix;
    }
}
