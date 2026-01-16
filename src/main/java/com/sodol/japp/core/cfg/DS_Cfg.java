package com.sodol.japp.core.cfg;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Base marker interface for all settings POJOs.
 * Implement DS_SingleRowSettings or DS_MultiRowSettings, not this directly.
 */
public interface DS_Cfg {

    /**
     * Determines how nested POJO fields are stored.
     *
     * @param fieldName The protected field name containing a nested POJO
     * @return true = flatten into parent table with prefixed columns (default);
     *         false = not supported (throws IllegalArgumentException)
     */
    default boolean shouldFlattenORMFiled(String fieldName) {
        return false;
    }

    // =========================================================================
    // File-based persistence (for root objects)
    // =========================================================================

    default void loadCfg() {
        AppCfgJson.load(this);
    }

    default void saveCfg() {
        AppCfgJson.save(this);
    }

    // =========================================================================
    // Node-based persistence (for nested objects within parent JSON)
    // =========================================================================

    /**
     * Load this object's fields from a JSON node.
     * Called by ORM when processing nested DS_Cfg fields.
     * Override to add custom pre/post load logic.
     *
     * @param node   The JSON node containing this object's data
     * @param parent The parent object (for resolving constructor args in polymorphic fields)
     */
    default void loadFromNode(JsonNode node, Object parent) {
        AppCfgJson.loadObjectFromNode(this, node, parent);
    }

    /**
     * Save this object's fields to a JSON node.
     * Called by ORM when processing nested DS_Cfg fields.
     * Override to add custom pre/post save logic.
     *
     * @return ObjectNode containing this object's serialized fields
     */
    default ObjectNode saveToNode() {
        return AppCfgJson.objectToNode(this);
    }

}
