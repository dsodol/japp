package com.sodol.dscw.subapps.kleopatra;

/**
 * Immutable model information for Claude API models.
 * Contains pricing data for cost calculation.
 */
public record ModelInfo(
    String id,           // API model ID (e.g., "claude-3-haiku-20240307")
    String displayName,  // Human-readable name (e.g., "Haiku 3")
    int contextWindow,   // Max tokens (200K for all current models)
    double inputPrice,   // USD per million input tokens
    double outputPrice   // USD per million output tokens
) {
    /**
     * Format for dropdown display: "DisplayName - $in/$out"
     */
    public String getDropdownLabel() {
        return String.format("%s - $%.2f/$%.2f", displayName, inputPrice, outputPrice);
    }

    /**
     * Calculate cost for given token counts.
     */
    public double calculateCost(int inputTokens, int outputTokens) {
        double inputCost = (inputTokens / 1_000_000.0) * inputPrice;
        double outputCost = (outputTokens / 1_000_000.0) * outputPrice;
        return inputCost + outputCost;
    }
}
