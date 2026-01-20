package com.sodol.dscw.settings2;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field for ORM persistence.
 * Only fields with this annotation are persisted to the database.
 * Visibility (public/protected/private) does not affect persistence.
 *
 * <p>This allows inheritance to work naturally — parent class fields
 * without @DS_ORM are not persisted even if protected.</p>
 *
 * <p>Example usage:</p>
 * <pre>
 * public class MySettings implements DS_SingleRowSettings {
 *     @DS_ORM protected String name = "default";
 *     @DS_ORM protected int count = 0;
 *
 *     private String transientField;  // Not persisted (no annotation)
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_ORM {
}
