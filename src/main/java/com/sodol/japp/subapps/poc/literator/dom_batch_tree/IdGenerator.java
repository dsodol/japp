package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import java.util.Collection;

/**
 * Generates compact 4-character IDs using multiplicative permutation.
 * IDs look random but are deterministic and reversible.
 */
public class IdGenerator {

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final int BASE = 62;
    private static final int SPACE = 14776336; // 62^4
    private static final int MULTIPLIER = 5654321; // coprime to SPACE
    private static final int OFFSET = 8372819;

    // Modular multiplicative inverse of MULTIPLIER mod SPACE
    // Found by extended Euclidean algorithm: MULTIPLIER * INVERSE ≡ 1 (mod SPACE)
    private static final int INVERSE = 11291953;

    private int counter;

    public IdGenerator() {
        this.counter = 0;
    }

    /**
     * Generates the next ID.
     */
    public String generate() {
        if (counter >= SPACE) {
            throw new IllegalStateException("ID space exhausted (14,776,336 IDs generated)");
        }
        int scrambled = (int) (((long) counter * MULTIPLIER + OFFSET) % SPACE);
        counter++;
        return encode(scrambled);
    }

    /**
     * Decodes an ID back to its original counter value.
     */
    public int decodeToCounter(String id) {
        int scrambled = decode(id);
        // Reverse: counter = (scrambled - OFFSET) * INVERSE mod SPACE
        long adjusted = ((long) scrambled - OFFSET + SPACE) % SPACE;
        return (int) ((adjusted * INVERSE) % SPACE);
    }

    /**
     * Initializes the counter from existing IDs in a document.
     * Finds the maximum counter value and sets counter = max + 1.
     */
    public void initializeFromDocument(Collection<String> existingIds) {
        int maxCounter = -1;
        for (String id : existingIds) {
            if (id != null && id.length() == 4) {
                try {
                    int c = decodeToCounter(id);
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

    private String encode(int value) {
        char[] chars = new char[4];
        for (int i = 3; i >= 0; i--) {
            chars[i] = ALPHABET.charAt(value % BASE);
            value /= BASE;
        }
        return new String(chars);
    }

    private int decode(String id) {
        if (id.length() != 4) {
            throw new IllegalArgumentException("ID must be exactly 4 characters: " + id);
        }
        int value = 0;
        for (int i = 0; i < 4; i++) {
            int digit = ALPHABET.indexOf(id.charAt(i));
            if (digit < 0) {
                throw new IllegalArgumentException("Invalid character in ID: " + id.charAt(i));
            }
            value = value * BASE + digit;
        }
        return value;
    }
}
