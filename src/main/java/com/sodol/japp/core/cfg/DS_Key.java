package com.sodol.japp.core.cfg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field as the key for multi-row storage.
 *
 * <p>Used with {@link DS_MultiRowCollection} and {@link DS_SingleRecordFromMultiRow}.
 * The key field type must implement {@code equals()} and {@code hashCode()}.
 *
 * <p>Example:
 * <pre>{@code
 * public class RecentFileRow implements DS_Cfg {
 *     @DS_ORM @DS_Key protected String path;
 *     @DS_ORM protected long timestamp;
 * }
 * }</pre>
 *
 * <p>Only one field per class may have this annotation.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_Key {
}
