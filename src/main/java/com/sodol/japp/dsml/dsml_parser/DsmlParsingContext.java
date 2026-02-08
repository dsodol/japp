package com.sodol.japp.dsml.dsml_parser;

import com.sodol.japp.dsml.Document;
import com.sodol.japp.dsml.DsmlIdGenerator;

import java.util.HashSet;
import java.util.Set;

/**
 * Shared state for DSML parsing.
 * Passed through all parser instances during a single parse operation.
 */
public class DsmlParsingContext {

    private final Document document;
    private final Set<String> seenIds = new HashSet<>();
    private int invalidIdCount = 0;

    public DsmlParsingContext(Document document) {
        this.document = document;
    }

    public Document getDocument() {
        return document;
    }

    public DsmlIdGenerator getIdGenerator() {
        return document.getDsmlIdGenerator();
    }

    public boolean hasSeenId(String id) {
        return seenIds.contains(id);
    }

    public void markIdSeen(String id) {
        seenIds.add(id);
    }

    public void incrementInvalidIdCount() {
        invalidIdCount++;
    }

    public int getInvalidIdCount() {
        return invalidIdCount;
    }
}
