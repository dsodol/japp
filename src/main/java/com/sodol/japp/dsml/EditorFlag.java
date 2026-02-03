package com.sodol.japp.dsml;

/**
 * Named boolean flags for the DSML editor.
 * Each constant knows how to apply itself to a Document and read its current value.
 * <p>
 * Used by {@link DsmlEditorBase} for generic flag management with change listeners.
 */
public enum EditorFlag {

    SHOW_BORDERS {
        @Override
        void apply(Document doc, boolean value) {
            doc.setShowBorder(value);
        }

        @Override
        boolean read(Document doc) {
            return doc.isShowBorder();
        }
    };

    abstract void apply(Document doc, boolean value);

    abstract boolean read(Document doc);
}
