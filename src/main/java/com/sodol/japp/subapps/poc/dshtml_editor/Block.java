package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.ArrayList;
import java.util.List;

/**
 * A block-level element: h1, h2, h3, or p.
 * Contains a list of text runs with potentially different styles.
 */
public class Block {

    public enum Type {
        H1, H2, H3, P
    }

    public final Type type;
    public final List<TextRun> runs;

    public Block(Type type) {
        this.type = type;
        this.runs = new ArrayList<>();
    }

    public void addRun(TextRun run) {
        runs.add(run);
    }

    /**
     * Get the full text content of this block (all runs concatenated).
     */
    public String getText() {
        StringBuilder sb = new StringBuilder();
        for (TextRun run : runs) {
            sb.append(run.text);
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return "Block[" + type + " runs=" + runs.size() + " text=\"" + getText() + "\"]";
    }
}
