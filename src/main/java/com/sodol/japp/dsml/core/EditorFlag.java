package com.sodol.japp.dsml.core;

/**
 * Named boolean flags for the DSML editor.
 * Each constant knows how to apply itself to a Document and read its current value.
 * <p>
 * Used by {@link DsmlEditorBase} for generic flag management with change listeners.
 */
public enum EditorFlag {

    SHOW_BORDERS {
        @Override
        void apply(DsmlGenericDocument doc, boolean value) {
            doc.setShowBorder(value);
        }

        @Override
        boolean read(DsmlGenericDocument doc) {
            return doc.isShowBorder();
        }
    },

    SHOW_TEXT_RUNS {
        @Override
        void apply(DsmlGenericDocument doc, boolean value) {
            doc.setShowTextRuns(value);
        }

        @Override
        boolean read(DsmlGenericDocument doc) {
            return doc.isShowTextRuns();
        }
    },

    SHOW_EOLS {
        @Override
        void apply(DsmlGenericDocument doc, boolean value) {
            doc.setShowEols(value);
        }

        @Override
        boolean read(DsmlGenericDocument doc) {
            return doc.isShowEols();
        }
    };

    abstract void apply(DsmlGenericDocument doc, boolean value);

    abstract boolean read(DsmlGenericDocument doc);
}
