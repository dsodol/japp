package com.sodol.japp.core.cfg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field for polymorphic ORM persistence.
 * Use together with @DS_ORM on fields whose declared type is abstract/interface.
 *
 * <p>When saving: stores the concrete class FQCN as "_type" alongside the object's fields.</p>
 * <p>When loading: reads "_type", instantiates the class using specified constructor args,
 * then populates fields from JSON.</p>
 *
 * <p>Example usage:</p>
 * <pre>
 * public class MyApp implements DS_SingleRowCfg {
 *     protected Composite contentArea;  // Constructor arg source
 *
 *     @DS_ORM
 *     @DS_ORM_POLY(args = {"contentArea"})
 *     protected DSLayout layout;
 * }
 * </pre>
 *
 * <p>JSON format:</p>
 * <pre>
 * {
 *     "layout": {
 *         "_type": "com.sodol.japp.core.layouts.ThreePanelLayout",
 *         "leftWeight": 20,
 *         "centerWeight": 60,
 *         "rightWeight": 20
 *     }
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_ORM_POLY {
    /**
     * Field names in the containing class to pass as constructor arguments.
     * Fields are resolved and passed in order to the concrete class constructor.
     *
     * <p>Example: {@code args = {"contentArea"}} will read {@code this.contentArea}
     * and pass it to the constructor of the concrete type.</p>
     */
    String[] args() default {};
}
