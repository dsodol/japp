package com.sodol.japp.core.cfg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a Map field as the row collection for {@link DS_MultiRowCollection}.
 *
 * <p>The annotated field must be of type {@code Map<KeyType, RowClass>}.
 * The annotation parameter specifies the row class.
 *
 * <p>Example:
 * <pre>{@code
 * public class RecentFilesSettings implements DS_MultiRowCollection {
 *     @DS_Rows(RecentFileRow.class)
 *     private Map<String, RecentFileRow> rows = new LinkedHashMap<>();
 * }
 * }</pre>
 *
 * <p>Only one field per class may have this annotation.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_Rows {
    /**
     * The row class that defines the record structure.
     * This class must have a {@code @DS_Key} field.
     */
    Class<?> value();
}
