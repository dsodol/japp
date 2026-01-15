package com.sodol.japp.core.cfg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Provides a human-readable label for a field in the Options Dialog.
 * When not present, the field name is used as the label.
 *
 * <p>Example usage:</p>
 * <pre>
 * @DS_ORM @DS_Label("Application Font")
 * protected FontDataCfg appFontDataCfg;
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_Label {
    String value();
}
