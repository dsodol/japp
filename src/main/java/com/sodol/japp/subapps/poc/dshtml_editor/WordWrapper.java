package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.ArrayList;
import java.util.List;

/**
 * Word wraps measured characters to fit within a viewport width.
 * Breaks at word boundaries (spaces).
 */
public class WordWrapper {

    /**
     * Wrap measured characters into lines.
     *
     * @param chars         Measured characters from a block
     * @param viewportWidth Available width in pixels
     * @return List of lines, each containing MeasuredChar list
     */
    public List<List<MeasuredChar>> wrap(List<MeasuredChar> chars, int viewportWidth) {
        if (chars.isEmpty()) {
            return List.of(new ArrayList<>());
        }

        List<List<MeasuredChar>> lines = new ArrayList<>();
        List<MeasuredChar> currentLine = new ArrayList<>();
        int currentLineWidth = 0;

        List<MeasuredChar> currentWord = new ArrayList<>();
        int currentWordWidth = 0;

        for (MeasuredChar mc : chars) {
            if (mc.isSpace()) {
                // End of word - try to add word + space to current line
                int totalWidth = currentLineWidth + currentWordWidth + mc.width;

                if (totalWidth <= viewportWidth || currentLine.isEmpty()) {
                    // Fits (or line is empty, must accept something)
                    currentLine.addAll(currentWord);
                    currentLine.add(mc);
                    currentLineWidth += currentWordWidth + mc.width;
                } else {
                    // Doesn't fit - emit current line, start new line with word
                    if (!currentLine.isEmpty()) {
                        lines.add(currentLine);
                    }
                    currentLine = new ArrayList<>(currentWord);
                    currentLine.add(mc);
                    currentLineWidth = currentWordWidth + mc.width;
                }

                currentWord.clear();
                currentWordWidth = 0;
            } else {
                // Build up current word
                currentWord.add(mc);
                currentWordWidth += mc.width;

                // Handle very long words that exceed viewport
                if (currentWordWidth > viewportWidth && currentWord.size() > 1) {
                    // Word is too long - break it
                    // First, flush any pending line content
                    if (!currentLine.isEmpty()) {
                        lines.add(currentLine);
                        currentLine = new ArrayList<>();
                        currentLineWidth = 0;
                    }

                    // Add as much of the word as fits
                    int wordWidth = 0;
                    for (int i = 0; i < currentWord.size(); i++) {
                        MeasuredChar wc = currentWord.get(i);
                        if (wordWidth + wc.width > viewportWidth && !currentLine.isEmpty()) {
                            // Emit line and continue
                            lines.add(currentLine);
                            currentLine = new ArrayList<>();
                            currentLineWidth = 0;
                            wordWidth = 0;
                        }
                        currentLine.add(wc);
                        wordWidth += wc.width;
                        currentLineWidth += wc.width;
                    }
                    currentWord.clear();
                    currentWordWidth = 0;
                }
            }
        }

        // Handle remaining word
        if (!currentWord.isEmpty()) {
            int totalWidth = currentLineWidth + currentWordWidth;

            if (totalWidth <= viewportWidth || currentLine.isEmpty()) {
                currentLine.addAll(currentWord);
            } else {
                // Doesn't fit - emit current line, start new with word
                if (!currentLine.isEmpty()) {
                    lines.add(currentLine);
                }
                currentLine = new ArrayList<>(currentWord);
            }
        }

        // Emit final line
        if (!currentLine.isEmpty()) {
            lines.add(currentLine);
        }

        // Ensure at least one empty line for empty input
        if (lines.isEmpty()) {
            lines.add(new ArrayList<>());
        }

        return lines;
    }
}
