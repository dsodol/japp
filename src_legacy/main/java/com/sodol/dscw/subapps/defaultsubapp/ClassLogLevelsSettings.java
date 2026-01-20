package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for per-class log level overrides.
 *
 * @see ClassLogLevelRow Row class that defines table columns
 */
public class ClassLogLevelsSettings implements DS_MultiRowCollection {

    private List<ClassLogLevelRow> rows = new ArrayList<>();

    @Override
    public Class<?> getRowClass() {
        return ClassLogLevelRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"className"};
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    // ORM accessors
    public List<ClassLogLevelRow> getRows() { return rows; }
    public void setRows(List<ClassLogLevelRow> rows) { this.rows = rows; }

    // Business methods
    public void add(ClassLogLevelRow row) {
        rows.add(row);
    }

    public void remove(String className) {
        rows.removeIf(row -> row.getClassName().equals(className));
    }

    public ClassLogLevelRow find(String className) {
        return rows.stream()
            .filter(row -> row.getClassName().equals(className))
            .findFirst()
            .orElse(null);
    }

    public LogLevel getLevel(String className) {
        ClassLogLevelRow row = find(className);
        return row != null ? row.getLevel() : null;
    }
}
