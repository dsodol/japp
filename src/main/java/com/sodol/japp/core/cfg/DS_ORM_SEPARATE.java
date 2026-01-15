package com.sodol.japp.core.cfg;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a nested DS_Cfg field for separate file storage.
 * Use together with @DS_ORM on fields whose type implements DS_Cfg.
 *
 * <p>When a field has both @DS_ORM and @DS_ORM_SEPARATE:</p>
 * <ul>
 *   <li>The field is NOT embedded in the parent JSON</li>
 *   <li>The field's value is stored in its own JSON file (named by class)</li>
 *   <li>Loading the parent cascades to load the separate file</li>
 *   <li>Saving the parent cascades to save the separate file</li>
 * </ul>
 *
 * <p>File naming follows the same convention as other configs:
 * {@code {baseDir}/{FQCN_with_underscores}.json}</p>
 *
 * <p>Multiple parents with @DS_ORM_SEPARATE fields of the same type
 * share a single file (singleton pattern).</p>
 *
 * <p>Example usage:</p>
 * <pre>
 * public class ParentCfg implements DS_SingleRowCfg {
 *     @DS_ORM protected String name = "parent";
 *
 *     // Stored in own file: com_sodol_SharedCfg.json
 *     @DS_ORM @DS_ORM_SEPARATE protected SharedCfg shared = new SharedCfg();
 * }
 * </pre>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface DS_ORM_SEPARATE {
}
