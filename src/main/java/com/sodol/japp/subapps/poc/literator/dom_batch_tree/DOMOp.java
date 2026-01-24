package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

/**
 * Semantic DOM operations for synchronous input handling.
 * Returned from handleInput, serialized to JSON, executed by JS.
 */
public sealed interface DOMOp {

    record InsertText(String elementId, int offset, String text) implements DOMOp {}

    record DeleteText(String elementId, int offset, int count) implements DOMOp {}

    record SetText(String elementId, String text) implements DOMOp {}

    record SetCaret(String elementId, int offset) implements DOMOp {}
}
