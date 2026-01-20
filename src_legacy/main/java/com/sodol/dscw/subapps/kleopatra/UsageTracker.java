package com.sodol.dscw.subapps.kleopatra;

// FrameInstanceSettings removed
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/**
 * Tracks API token usage and calculates costs.
 * Uses ModelInfo for accurate per-model pricing.
 */
public class UsageTracker {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Settings key prefix
    private static final String USAGE_KEY_PREFIX = "kleopatra.usage.";
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    // Session counters (in-memory only)
    private int sessionInputTokens = 0;
    private int sessionOutputTokens = 0;

    // Last request counters
    private int lastInputTokens = 0;
    private int lastOutputTokens = 0;

    // Current model for pricing
    private ModelInfo modelInfo = ModelRegistry.getDefaultModel();

    public UsageTracker() {
    }

    /**
     * Set the model for price calculations using ModelInfo.
     */
    public void setModelInfo(ModelInfo model) {
        this.modelInfo = model != null ? model : ModelRegistry.getDefaultModel();
    }

    /**
     * Set the model by ID. Falls back to default if not found.
     * @deprecated Use setModelInfo(ModelInfo) instead
     */
    @Deprecated
    public void setModel(String modelId) {
        ModelInfo info = ModelRegistry.getModelById(modelId);
        this.modelInfo = info != null ? info : ModelRegistry.getDefaultModel();
    }

    /**
     * Record a successful API call.
     */
    public void recordUsage(int inputTokens, int outputTokens) {
        // Update last request
        lastInputTokens = inputTokens;
        lastOutputTokens = outputTokens;

        // Update session totals
        sessionInputTokens += inputTokens;
        sessionOutputTokens += outputTokens;

        // Monthly totals persistence removed

        log.debug("Recorded usage: {} in, {} out (session: {} in, {} out)",
                inputTokens, outputTokens, sessionInputTokens, sessionOutputTokens);
    }

    /**
     * Get the settings key for the current month.
     */
    private String getCurrentMonthKey() {
        return USAGE_KEY_PREFIX + YearMonth.now().format(MONTH_FMT);
    }

    // =========================================================================
    // Last Request Stats
    // =========================================================================

    public int getLastInputTokens() {
        return lastInputTokens;
    }

    public int getLastOutputTokens() {
        return lastOutputTokens;
    }

    public double getLastCost() {
        return calculateCost(lastInputTokens, lastOutputTokens);
    }

    // =========================================================================
    // Session Stats
    // =========================================================================

    public int getSessionInputTokens() {
        return sessionInputTokens;
    }

    public int getSessionOutputTokens() {
        return sessionOutputTokens;
    }

    public double getSessionCost() {
        return calculateCost(sessionInputTokens, sessionOutputTokens);
    }

    // =========================================================================
    // Monthly Stats
    // =========================================================================

    public int getMonthInputTokens() {
        // Persistence removed - return session tokens
        return sessionInputTokens;
    }

    public int getMonthOutputTokens() {
        // Persistence removed - return session tokens
        return sessionOutputTokens;
    }

    public double getMonthCost() {
        return calculateCost(getMonthInputTokens(), getMonthOutputTokens());
    }

    // =========================================================================
    // Price Calculation
    // =========================================================================

    /**
     * Calculate cost in USD for given token counts.
     */
    public double calculateCost(int inputTokens, int outputTokens) {
        return modelInfo.calculateCost(inputTokens, outputTokens);
    }

    /**
     * Format cost as USD string.
     */
    public static String formatCost(double cost) {
        if (cost < 0.01) {
            return String.format("$%.4f", cost);
        } else if (cost < 1.0) {
            return String.format("$%.3f", cost);
        } else {
            return String.format("$%.2f", cost);
        }
    }

    /**
     * Format token count with K/M suffix.
     */
    public static String formatTokens(int tokens) {
        if (tokens < 1000) {
            return String.valueOf(tokens);
        } else if (tokens < 1_000_000) {
            return String.format("%.1fK", tokens / 1000.0);
        } else {
            return String.format("%.2fM", tokens / 1_000_000.0);
        }
    }
}
