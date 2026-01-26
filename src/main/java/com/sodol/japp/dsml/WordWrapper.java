package com.sodol.japp.dsml;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Word wrapper for text layout.
 *
 * <h2>Overview</h2>
 * <p>This class implements word wrapping using a three-pass algorithm that minimizes
 * mutations to the line structure. Rather than rebuilding lines from scratch on every
 * resize, it compares desired line breaks with existing line boundaries and makes
 * only the necessary adjustments.</p>
 *
 * <h2>Data Structures</h2>
 * <p>Each character box in the text is represented by a {@link WrapEntry} containing:</p>
 * <ul>
 *   <li>{@code width} — the pixel width of the character</li>
 *   <li>{@code canSplit} — true if a line break is permitted after this character (spaces)</li>
 *   <li>{@code lineStart} — output flag: true if a new line should begin at this character</li>
 *   <li>{@code box} — reference to the actual CharGridBox</li>
 * </ul>
 *
 * <h2>Algorithm</h2>
 *
 * <h3>Pass 1: Build Metadata</h3>
 * <p>Walk all existing lines and collect every box into a flat list of WrapEntry objects.
 * Record each box's width and whether it permits a split after it (spaces do, other
 * characters don't). Initialize all {@code lineStart} flags to false, except the first
 * entry which always starts a line.</p>
 *
 * <h3>Pass 2: Mark Line Starts</h3>
 * <p>Single loop through all entries. Track accumulated line width and the last position
 * where a split would be valid. At each entry:</p>
 * <ul>
 *   <li><b>Accumulate</b> — add entry's width to current line width</li>
 *   <li><b>Remember split point</b> — if canSplit=true, remember this as last valid split position</li>
 *   <li><b>Check overflow</b> — if line width exceeds available width:
 *     <ul>
 *       <li>If we have a valid split point: mark that position's entry as lineStart=true,
 *           reset line width to accumulation from that point</li>
 *       <li>If no valid split point (word longer than line): keep the word on current line,
 *           mark the NEXT entry as lineStart=true</li>
 *     </ul>
 *   </li>
 * </ul>
 * <p>After this pass, the metadata contains the complete wrap solution as lineStart flags.</p>
 *
 * <h3>Pass 3: Apply to Lines</h3>
 * <p>Single loop through entries, comparing lineStart flags with actual line membership.
 * Track the "current line" we're building. At each entry:</p>
 * <ul>
 *   <li><b>lineStart=true</b> (not first entry):
 *     <ul>
 *       <li>If box is on currentLine: SPLIT — detach box and successors, advance to next line,
 *           append the detached boxes there</li>
 *       <li>If box is already on a different line: just advance currentLine pointer</li>
 *     </ul>
 *   </li>
 *   <li><b>lineStart=false</b>:
 *     <ul>
 *       <li>If box is NOT on currentLine: JOIN — all lines after currentLine are obsolete
 *           and must be removed; then append box (and its successors) to currentLine</li>
 *       <li>If box is on currentLine: do nothing</li>
 *     </ul>
 *   </li>
 * </ul>
 * <p>After processing all entries, recalculate positions and heights for all lines.</p>
 *
 * <h2>Efficiency</h2>
 * <p>This approach avoids the "consolidate and rebuild" pattern. If the available width
 * hasn't changed, no lines are modified. If width changes slightly, only the affected
 * line boundaries are adjusted. The box chain structure remains intact; only line
 * membership (firstBox/lastBox pointers and box.line references) changes.</p>
 */
public class WordWrapper {

    protected final ArrayList<WrapEntry> entries = new ArrayList<>();

    protected List<CharGrid.CharGridLine> lines;

    protected int minWidth = 0;

    protected int availableWidth;

    protected static class WrapEntry {
        int width;
        boolean canSplitBefore;  // true if line break allowed BEFORE this entry
        boolean lineStart;
        CharGrid.CharGridLine.CharGridBox box;
        int row;
    }

    /**
     * Pass 1: Build metadata from existing lines.
     * Creates one WrapEntry per box with width, canSplit flag, and box reference.
     */
    protected void buildMetadata(List<CharGrid.CharGridLine> lines) {

        for (CharGrid.CharGridLine line : lines) {
            CharGrid.CharGridLine.CharGridBox box = line.firstBox;
            while (box != null) {
                WrapEntry entry = new WrapEntry();
                entry.width = box.getWidth();
                entry.canSplitBefore = false;  // will be set by markBreakPoints()
                entry.lineStart = false;
                entry.box = box;
                entries.add(entry);
                box = box.next;
            }
        }

        entries.get(0).lineStart = true;
        entries.get(0).canSplitBefore = false;

        markBreakPoints();

    }

    /**
     * Marks valid break points in metadata using Java's BreakIterator.
     * Sets canSplitBefore=true for entries where a line break is permitted.
     *
     */
    protected void markBreakPoints() {

        // Build text string from boxes
        StringBuilder sb = new StringBuilder();
        for (WrapEntry entry : entries) {
            sb.append(entry.box.ch);
        }
        String text = sb.toString();

        // Get break positions from BreakIterator
        BreakIterator lineBreaker = BreakIterator.getLineInstance();
        lineBreaker.setText(text);

        Set<Integer> breakPositions = new HashSet<>();
        int pos = lineBreaker.first();
        while (pos != BreakIterator.DONE) {
            breakPositions.add(pos);
            pos = lineBreaker.next();
        }

        // Mark entries where break is allowed before them
        for (int i = 1; i < entries.size(); i++) {
            entries.get(i).canSplitBefore = breakPositions.contains(i);
        }
    }

    /**
     * Pass 2: Mark line starts based on available width.
     * Single loop through entries, marking where new lines should begin.
     */
    protected void markLineStarts() {
        int lineWidth = 0;
        int lineStartIndex = 0;
        int lastSplitIndex = -1;  // -1 means no valid split point yet

        for (int i = 0; i < entries.size(); i++) {
            WrapEntry entry = entries.get(i);
            lineWidth += entry.width;

            // Remember valid split points - can split before next entry?
            //if (i + 1 < entries.size() && entries.get(i + 1).canSplitBefore) {
            //    lastSplitIndex = i + 1;  // next entry would start new line
            //}

            if (entry.canSplitBefore) {
                lastSplitIndex = i;
            }

            // Check overflow
            if (lineWidth > availableWidth) {
                if (lastSplitIndex > lineStartIndex) {
                    // Retract to last valid split point
                    entries.get(lastSplitIndex).lineStart = true;

                    // Recalculate lineWidth from split point to current position
                    lineWidth = 0;
                    for (int j = lastSplitIndex; j <= i; j++) {
                        lineWidth += entries.get(j).width;
                    }

                    lineStartIndex = lastSplitIndex;
                    lastSplitIndex = -1;
                } else if (i + 1 < entries.size()) {
                    // No valid split point — word longer than line
                    // Keep it, mark next entry as line start
                    if (lineWidth>minWidth) {
                        minWidth = lineWidth;
                    }
                    entries.get(i + 1).lineStart = true;
                    lineWidth = 0;
                    lineStartIndex = i + 1;
                    lastSplitIndex = -1;
                }
            }
        }
    }

    protected void removeAfter(int row) {
        CharGrid.CharGridLine.CharGridBox eolBox = lines.get(row).lastBox;
        for (int i=row+1; i<lines.size(); i++) {
            CharGrid.CharGridLine line = lines.get(i);
            CharGrid.CharGridLine.CharGridBox box = line.firstBox;
            eolBox.addSuccessor(box);
            eolBox = line.lastBox;
            line.getCharGrid().remove(line);
            lines.remove(row+1);
        }
    }


    /**
     * Pass 3: Apply wrap decisions to actual line structure.
     *
     */
    protected void applyToLines() {

        int row = -1;
        for (int i=0; i < entries.size(); i++) {
            WrapEntry entry = entries.get(i);
            if (entry.lineStart) {
                row++;
            }
            entry.row = row;
        }

        CharGrid.CharGridLine line = lines.get(0);

        CharGrid grid = line.getCharGrid();

        row = 0;

        for (int i=0; i < entries.size()-1; i++) {

            WrapEntry entry = entries.get(i);
            WrapEntry nextEntry = entries.get(i+1);

            if (entry.row == nextEntry.row) {
                if (entry.box.next==null) {
                    // we need to join
                    // all the following lines became obsolete
                    removeAfter(row);
                }
                continue;
            }
            else {
                //it's a line break

                if (entry.box.next == null) {
                    // it's already split properly
                    row ++;
                    continue;
                }
                else {
                    line.detachFrom(nextEntry.box);
                    line = grid.insertAfter(line);
                    line.append(nextEntry.box);
                    lines.add(line);
                    row++;
                }

            } // for (int i=0; i < entries.size()-1; i++)

        }

    }

    /**
     * Wrap text within available width.
     *
     * @param lines          the list of lines containing character boxes
     * @param availableWidth the maximum pixel width for each line
     */
    public void wrap(List<CharGrid.CharGridLine> lines, int availableWidth) {

        this.lines = lines;

        this.availableWidth = availableWidth;

        buildMetadata(lines);

        markLineStarts();

        applyToLines();
    }
}
