package com.sodol.japp.dsml.core;

import java.util.Collection;
import java.util.Random;

/**
 * Generates compact IDs: random letter prefix + base-62 encoded counter.
 * Format: [A-Za-z][0-9A-Za-z]+
 */
public class DsmlIdGenerator {

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int BASE = 62;

    private final Random random = new Random();
    private int counter;

    public DsmlIdGenerator() {
        this.counter = 0;
    }

    /**
     * Generates the next ID.
     */
    public String generate() {
        char prefix = LETTERS.charAt(random.nextInt(LETTERS.length()));
        String encoded = encode(counter);
        counter++;
        return prefix + encoded;
    }

    /**
     * Decodes an ID back to its counter value.
     * Skips the first character (random letter prefix).
     */
    public int decode(String id) {
        if (id.length() < 2) {
            throw new IllegalArgumentException("ID must be at least 2 characters: " + id);
        }
        int value = 0;
        for (int i = 1; i < id.length(); i++) {
            int digit = ALPHABET.indexOf(id.charAt(i));
            if (digit < 0) {
                throw new IllegalArgumentException("Invalid character in ID: " + id.charAt(i));
            }
            value = value * BASE + digit;
        }
        return value;
    }

    /**
     * Initializes the counter from existing IDs in a document.
     * Finds the maximum counter value and sets counter = max + 1.
     */
    public void initializeFromDocument(Collection<String> existingIds) {
        int maxCounter = -1;
        for (String id : existingIds) {
            if (id != null && id.length() >= 2) {
                try {
                    int c = decode(id);
                    if (c > maxCounter) {
                        maxCounter = c;
                    }
                } catch (IllegalArgumentException e) {
                    // Invalid ID format, skip
                }
            }
        }
        this.counter = maxCounter + 1;
    }

    /**
     * Returns current counter value (for testing/debugging).
     */
    public int getCounter() {
        return counter;
    }

    /**
     * Sets counter directly (for testing).
     */
    public void setCounter(int counter) {
        this.counter = counter;
    }

    /**
     * Checks if the ID has valid format: letter prefix + base-62 digits.
     * Actually parses the ID to ensure it's valid.
     */
    public boolean isValidFormat(String id) {
        if (id == null || id.length() < 2) return false;
        if (LETTERS.indexOf(id.charAt(0)) < 0) return false;
        try {
            decode(id);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Updates counter if the decoded ID value is >= current counter.
     * Call only after validating format with isValidFormat().
     */
    public void updateMaxIfNeeded(String id) {
        int value = decode(id);
        if (value >= counter) {
            counter = value + 1;
        }
    }

    private String encode(int value) {
        if (value == 0) {
            return String.valueOf(ALPHABET.charAt(0));
        }
        StringBuilder sb = new StringBuilder();
        while (value > 0) {
            sb.append(ALPHABET.charAt(value % BASE));
            value /= BASE;
        }
        return sb.reverse().toString();
    }
}
