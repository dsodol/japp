package com.sodol.dscw.settings2.pojo;

import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for per-class view level filtering.
 *
 * Controls what log levels appear in LogFrame display for each class,
 * separate from actual logger levels.
 *
 * @see ClassViewLevelRow Row class that defines table columns
 */
public class ClassViewLevelsSettings implements DS_MultiRowCollection {

    private List<ClassViewLevelRow> rows = new ArrayList<>();

    @Override
    public Class<?> getRowClass() {
        return ClassViewLevelRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"className"};
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    public List<ClassViewLevelRow> getRows() { return rows; }
    public void setRows(List<ClassViewLevelRow> rows) { this.rows = rows; }

    // Business methods
    public void add(ClassViewLevelRow row) {
        rows.add(row);
    }

    public void remove(String className) {
        rows.removeIf(row -> row.getClassName().equals(className));
    }

    public ClassViewLevelRow find(String className) {
        return rows.stream()
            .filter(row -> row.getClassName().equals(className))
            .findFirst()
            .orElse(null);
    }
}
