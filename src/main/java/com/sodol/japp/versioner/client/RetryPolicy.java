package com.sodol.japp.versioner.client;

/**
 * Configuration for connection retry behavior.
 * Use factory methods to create common policies.
 */
public class RetryPolicy {

    /** Infinite retries */
    public static final int INFINITE = -1;

    private final int maxAttempts;
    private final long initialDelayMs;
    private final long maxDelayMs;
    private final double backoffMultiplier;

    public RetryPolicy(int maxAttempts, long initialDelayMs, long maxDelayMs, double backoffMultiplier) {
        this.maxAttempts = maxAttempts;
        this.initialDelayMs = initialDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.backoffMultiplier = backoffMultiplier;
    }

    /**
     * No retry - single attempt only.
     */
    public static RetryPolicy noRetry() {
        return new RetryPolicy(1, 0, 0, 1.0);
    }

    /**
     * Limited retry for UI applications.
     * @param attempts Maximum number of attempts (e.g., 5)
     */
    public static RetryPolicy limited(int attempts) {
        return new RetryPolicy(attempts, 2000, 10000, 1.5);
    }

    /**
     * Permanent retry for background services.
     * Retries indefinitely with exponential backoff.
     */
    public static RetryPolicy permanent() {
        return new RetryPolicy(INFINITE, 1000, 30000, 2.0);
    }

    /**
     * Calculate delay for a given attempt number (1-based).
     */
    public long getDelayForAttempt(int attempt) {
        if (attempt <= 1) {
            return initialDelayMs;
        }
        double delay = initialDelayMs * Math.pow(backoffMultiplier, attempt - 1);
        return Math.min((long) delay, maxDelayMs);
    }

    /**
     * Check if another retry should be attempted.
     * @param currentAttempt The attempt that just failed (1-based)
     */
    public boolean shouldRetry(int currentAttempt) {
        if (maxAttempts == INFINITE) {
            return true;
        }
        return currentAttempt < maxAttempts;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public long getInitialDelayMs() {
        return initialDelayMs;
    }

    public long getMaxDelayMs() {
        return maxDelayMs;
    }

    public double getBackoffMultiplier() {
        return backoffMultiplier;
    }

    public boolean isInfinite() {
        return maxAttempts == INFINITE;
    }
}
