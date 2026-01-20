package com.sodol.dscw.subapps.kleopatra;

import java.util.List;

/**
 * Static catalog of available Claude API models with pricing.
 *
 * Pricing source: https://www.anthropic.com/pricing (as of 2025-01)
 * Update this class when Anthropic changes pricing.
 */
public class ModelRegistry {

    private static final List<ModelInfo> MODELS = List.of(
        new ModelInfo("claude-3-haiku-20240307", "Haiku 3", 200_000, 0.25, 1.25),
        new ModelInfo("claude-3-5-haiku-20241022", "Haiku 3.5", 200_000, 0.80, 4.00),
        new ModelInfo("claude-3-5-sonnet-20241022", "Sonnet 3.5", 200_000, 3.00, 15.00),
        new ModelInfo("claude-sonnet-4-20250514", "Sonnet 4", 200_000, 3.00, 15.00),
        new ModelInfo("claude-opus-4-20250514", "Opus 4", 200_000, 15.00, 75.00),
        new ModelInfo("claude-sonnet-4-5-20250514", "Sonnet 4.5", 200_000, 3.00, 15.00),
        new ModelInfo("claude-opus-4-5-20251101", "Opus 4.5", 200_000, 5.00, 25.00)
    );

    // Default to Haiku 3.5 - good balance of cost and capability
    private static final String DEFAULT_MODEL_ID = "claude-3-5-haiku-20241022";

    /**
     * Get all available models.
     */
    public static List<ModelInfo> getAllModels() {
        return MODELS;
    }

    /**
     * Look up a model by its API ID.
     * Returns null if not found.
     */
    public static ModelInfo getModelById(String id) {
        if (id == null) return null;
        for (ModelInfo model : MODELS) {
            if (model.id().equals(id)) {
                return model;
            }
        }
        return null;
    }

    /**
     * Get the default model (Haiku 3.5).
     */
    public static ModelInfo getDefaultModel() {
        return getModelById(DEFAULT_MODEL_ID);
    }
}
