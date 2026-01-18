package com.sodol.japp.ui.options;

import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.RectangleCfg;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_ORM;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Utility methods for converting between DS_Cfg objects, edit trees, and UI.
 */
public class CfgEditUtils {
    
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    
    /**
     * Build a CfgEditInfo tree from a DS_Cfg object.
     * Scans all @DS_ORM fields and creates FieldEditInfo for each.
     */
    public static CfgEditInfo toEditInfo(DS_Cfg cfg) {
        if (cfg == null) {
            return null;
        }
        
        CfgEditInfo editInfo = new CfgEditInfo(cfg);
        
        // Collect all fields from class hierarchy
        List<Field> fields = collectOrmFields(cfg.getClass());
        
        for (Field field : fields) {
            // Skip hidden fields
            if (field.isAnnotationPresent(DS_No_UI_Gen.class)) {
                continue;
            }

            field.setAccessible(true);

            String fieldName = field.getName();
            String label = getLabel(field);
            Class<?> type = field.getType();
            
            Object value = null;
            try {
                value = field.get(cfg);
            } catch (IllegalAccessException e) {
                log.error("Cannot access field {}: {}", fieldName, e.getMessage());
                continue;
            }
            
            boolean isNested = DS_Cfg.class.isAssignableFrom(type);
            FieldEditInfo fieldInfo = new FieldEditInfo(fieldName, label, type, field, value, isNested);
            
            // Recursively process nested DS_Cfg
            if (isNested && value != null) {
                CfgEditInfo nestedInfo = toEditInfo((DS_Cfg) value);
                fieldInfo.setNestedInfo(nestedInfo);
            }
            
            editInfo.put(fieldName, fieldInfo);
        }
        
        return editInfo;
    }
    
    /**
     * Collect all fields with @DS_ORM annotation from the class and its parents.
     */
    private static List<Field> collectOrmFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        
        while (clazz != null && clazz != Object.class) {
            for (Field field : clazz.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class)) {
                    result.add(field);
                }
            }
            clazz = clazz.getSuperclass();
        }
        
        return result;
    }
    
    /**
     * Get display label for a field.
     * Uses @DS_Label if present, otherwise derives from field name.
     */
    private static String getLabel(Field field) {
        DS_Label labelAnnotation = field.getAnnotation(DS_Label.class);
        if (labelAnnotation != null) {
            return labelAnnotation.value();
        }
        // Convert camelCase to Title Case with spaces
        return camelToTitle(field.getName());
    }
    
    /**
     * Convert camelCase to Title Case.
     * Example: "appFontDataCfg" -> "App Font Data Cfg"
     */
    private static String camelToTitle(String camel) {
        if (camel == null || camel.isEmpty()) {
            return camel;
        }
        
        StringBuilder result = new StringBuilder();
        result.append(Character.toUpperCase(camel.charAt(0)));
        
        for (int i = 1; i < camel.length(); i++) {
            char c = camel.charAt(i);
            if (Character.isUpperCase(c)) {
                result.append(' ');
            }
            result.append(c);
        }
        
        return result.toString();
    }
    
    /**
     * Create editor widgets for all fields in the edit info tree.
     * 
     * @param parent The parent composite (should have GridLayout with 2 columns)
     * @param editInfo The edit info tree
     */
    public static void createEditors(Composite parent, CfgEditInfo editInfo) {
        if (editInfo == null) {
            return;
        }
        
        for (FieldEditInfo fieldInfo : editInfo.values()) {
            createEditor(parent, fieldInfo);
        }
    }
    
    /**
     * Create an editor widget for a single field.
     */
    private static void createEditor(Composite parent, FieldEditInfo fieldInfo) {
        Class<?> type = fieldInfo.getType();

        // Special types FIRST (before generic nested check)
        if (FontDataCfg.class.isAssignableFrom(type)) {
            createFontEditor(parent, fieldInfo);
            return;
        }
        if (RectangleCfg.class.isAssignableFrom(type)) {
            createRectangleEditor(parent, fieldInfo);
            return;
        }

        // Generic nested DS_Cfg (after special types)
        if (fieldInfo.isNested()) {
            createNestedEditor(parent, fieldInfo);
            return;
        }

        // Standard type editors
        if (type == String.class) {
            createStringEditor(parent, fieldInfo);
        } else if (type == int.class || type == Integer.class) {
            createIntEditor(parent, fieldInfo);
        } else if (type == long.class || type == Long.class) {
            createLongEditor(parent, fieldInfo);
        } else if (type == boolean.class || type == Boolean.class) {
            createBooleanEditor(parent, fieldInfo);
        } else if (type == Path.class) {
            createPathTypeEditor(parent, fieldInfo);
        } else if (type.isEnum()) {
            createEnumEditor(parent, fieldInfo);
        } else {
            // Fallback: show as read-only text
            createReadOnlyEditor(parent, fieldInfo);
        }
    }
    
    private static void createStringEditor(Composite parent, FieldEditInfo fieldInfo) {
        // Check if this is a path field
        if (fieldInfo.getFieldName().endsWith("Path")) {
            createPathEditor(parent, fieldInfo);
            return;
        }

        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        Text text = new Text(parent, SWT.BORDER);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            text.setText(value.toString());
        }

        text.addModifyListener(e -> fieldInfo.setEditedValue(text.getText()));
    }

    private static void createPathEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        Composite pathComp = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(2, false);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        pathComp.setLayout(gl);
        pathComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Text pathText = new Text(pathComp, SWT.BORDER);
        GridData textGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        textGd.minimumWidth = 250;  // ~30 chars at typical font
        pathText.setLayoutData(textGd);

        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            pathText.setText(value.toString());
        }

        pathText.addModifyListener(e -> fieldInfo.setEditedValue(pathText.getText()));

        Button browseBtn = new Button(pathComp, SWT.PUSH);
        browseBtn.setText("...");
        browseBtn.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                DirectoryDialog dialog = new DirectoryDialog(parent.getShell());
                dialog.setText("Select Directory");
                String currentPath = pathText.getText();
                if (!currentPath.isEmpty()) {
                    dialog.setFilterPath(currentPath);
                }
                String selected = dialog.open();
                if (selected != null) {
                    pathText.setText(selected);
                    fieldInfo.setEditedValue(selected);
                }
            }
        });
    }

    /**
     * Create editor for Path type fields.
     * Field name ending with "Dir" uses DirectoryDialog, otherwise FileDialog.
     */
    private static void createPathTypeEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        Composite pathComp = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(2, false);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        pathComp.setLayout(gl);
        pathComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Text pathText = new Text(pathComp, SWT.BORDER);
        GridData textGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        textGd.minimumWidth = 250;
        pathText.setLayoutData(textGd);

        Path value = (Path) fieldInfo.getCurrentValue();
        if (value != null) {
            pathText.setText(value.toString());
        }

        pathText.addModifyListener(e -> {
            String text = pathText.getText();
            fieldInfo.setEditedValue(text.isEmpty() ? null : Path.of(text));
        });

        Button browseBtn = new Button(pathComp, SWT.PUSH);
        browseBtn.setText("...");

        boolean isDir = fieldInfo.getFieldName().endsWith("Dir");
        browseBtn.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                String currentPath = pathText.getText();
                String selected;

                if (isDir) {
                    DirectoryDialog dialog = new DirectoryDialog(parent.getShell());
                    dialog.setText("Select Directory");
                    if (!currentPath.isEmpty()) {
                        dialog.setFilterPath(currentPath);
                    }
                    selected = dialog.open();
                } else {
                    FileDialog dialog = new FileDialog(parent.getShell(), SWT.OPEN);
                    dialog.setText("Select File");
                    if (!currentPath.isEmpty()) {
                        Path p = Path.of(currentPath);
                        if (p.getParent() != null) {
                            dialog.setFilterPath(p.getParent().toString());
                        }
                        if (p.getFileName() != null) {
                            dialog.setFileName(p.getFileName().toString());
                        }
                    }
                    selected = dialog.open();
                }

                if (selected != null) {
                    pathText.setText(selected);
                    fieldInfo.setEditedValue(Path.of(selected));
                }
            }
        });
    }

    private static void createIntEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        Spinner spinner = new Spinner(parent, SWT.BORDER);
        spinner.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        spinner.setMinimum(Integer.MIN_VALUE);
        spinner.setMaximum(Integer.MAX_VALUE);
        
        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            spinner.setSelection((Integer) value);
        }
        
        spinner.addModifyListener(e -> fieldInfo.setEditedValue(spinner.getSelection()));
    }
    
    private static void createLongEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        // Spinner doesn't support long, use Text with validation
        Text text = new Text(parent, SWT.BORDER);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            text.setText(value.toString());
        }
        
        text.addModifyListener(e -> {
            try {
                fieldInfo.setEditedValue(Long.parseLong(text.getText()));
            } catch (NumberFormatException ex) {
                // Keep previous value on invalid input
            }
        });
    }
    
    private static void createBooleanEditor(Composite parent, FieldEditInfo fieldInfo) {
        // Empty label cell for alignment
        Label spacer = new Label(parent, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        Button checkbox = new Button(parent, SWT.CHECK);
        checkbox.setText(fieldInfo.getLabel());
        checkbox.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        
        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            checkbox.setSelection((Boolean) value);
        }
        
        checkbox.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                fieldInfo.setEditedValue(checkbox.getSelection());
            }
        });
    }
    
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void createEnumEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        Combo combo = new Combo(parent, SWT.DROP_DOWN | SWT.READ_ONLY);
        combo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        
        Class<? extends Enum> enumType = (Class<? extends Enum>) fieldInfo.getType();
        Enum[] constants = enumType.getEnumConstants();
        
        for (Enum constant : constants) {
            combo.add(constant.name());
        }
        
        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            combo.setText(((Enum<?>) value).name());
        }
        
        combo.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                String selected = combo.getText();
                for (Enum constant : constants) {
                    if (constant.name().equals(selected)) {
                        fieldInfo.setEditedValue(constant);
                        break;
                    }
                }
            }
        });
    }
    
    private static void createFontEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        Composite fontComp = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(2, false);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        fontComp.setLayout(gl);
        fontComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Text fontText = new Text(fontComp, SWT.BORDER | SWT.READ_ONLY);
        fontText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Button browseBtn = new Button(fontComp, SWT.PUSH);
        browseBtn.setText("...");
        
        FontDataCfg fontCfg = (FontDataCfg) fieldInfo.getCurrentValue();
        if (fontCfg != null) {
            fontText.setText(fontCfg.getName() + ", " + fontCfg.getHeight() + "pt");
        }
        
        browseBtn.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
            @Override
            public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
                FontDialog dialog = new FontDialog(parent.getShell());
                FontDataCfg current = (FontDataCfg) fieldInfo.getEditedValue();
                if (current != null) {
                    dialog.setFontList(new FontData[] { current.toFontData() });
                }
                FontData result = dialog.open();
                if (result != null) {
                    FontDataCfg newCfg = new FontDataCfg();
                    newCfg.fromFontData(result);
                    fieldInfo.setEditedValue(newCfg);
                    fontText.setText(newCfg.getName() + ", " + newCfg.getHeight() + "pt");
                }
            }
        });
    }
    
    private static void createRectangleEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.TOP, false, false));
        
        Composite rectComp = new Composite(parent, SWT.NONE);
        GridLayout gl = new GridLayout(4, false);
        gl.marginWidth = 0;
        gl.marginHeight = 0;
        rectComp.setLayout(gl);
        rectComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        RectangleCfg rectCfg = (RectangleCfg) fieldInfo.getCurrentValue();
        if (rectCfg == null) {
            rectCfg = new RectangleCfg();
        }
        
        // Create a working copy for edits
        final RectangleCfg workingCopy = new RectangleCfg();
        workingCopy.setX(rectCfg.getX());
        workingCopy.setY(rectCfg.getY());
        workingCopy.setWidth(rectCfg.getWidth());
        workingCopy.setHeight(rectCfg.getHeight());
        fieldInfo.setEditedValue(workingCopy);
        
        createLabeledSpinner(rectComp, "X:", rectCfg.getX(), val -> workingCopy.setX(val));
        createLabeledSpinner(rectComp, "Y:", rectCfg.getY(), val -> workingCopy.setY(val));
        createLabeledSpinner(rectComp, "W:", rectCfg.getWidth(), val -> workingCopy.setWidth(val));
        createLabeledSpinner(rectComp, "H:", rectCfg.getHeight(), val -> workingCopy.setHeight(val));
    }
    
    private static void createLabeledSpinner(Composite parent, String labelText, int value, 
                                              java.util.function.IntConsumer onChange) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(labelText);
        
        Spinner spinner = new Spinner(parent, SWT.BORDER);
        spinner.setMinimum(Integer.MIN_VALUE);
        spinner.setMaximum(Integer.MAX_VALUE);
        spinner.setSelection(value);
        
        spinner.addModifyListener(e -> onChange.accept(spinner.getSelection()));
    }
    
    private static void createNestedEditor(Composite parent, FieldEditInfo fieldInfo) {
        // Nested DS_Cfg goes in a Group spanning both columns
        Group group = new Group(parent, SWT.SHADOW_ETCHED_IN);
        group.setText(fieldInfo.getLabel());
        
        GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
        gd.horizontalSpan = 2;
        group.setLayoutData(gd);
        
        GridLayout gl = new GridLayout(2, false);
        gl.marginWidth = 10;
        gl.marginHeight = 10;
        group.setLayout(gl);
        
        if (fieldInfo.getNestedInfo() != null) {
            createEditors(group, fieldInfo.getNestedInfo());
        }
    }
    
    private static void createReadOnlyEditor(Composite parent, FieldEditInfo fieldInfo) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(fieldInfo.getLabel() + ":");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        
        Text text = new Text(parent, SWT.BORDER | SWT.READ_ONLY);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Object value = fieldInfo.getCurrentValue();
        if (value != null) {
            text.setText(value.toString());
        }
    }
    
    /**
     * Generate a beveled panel with auto-generated editors for a config object.
     * Returns CfgUI containing the panel and working copy.
     *
     * @param parent The parent composite
     * @param label  The label for the beveled panel
     * @param cfg    The config object to generate UI for
     * @return CfgUI wrapping the panel and editInfo
     */
    public static CfgUI generateUIFromCfg(Composite parent, String label, DS_Cfg cfg) {
        // Create working copy
        CfgEditInfo editInfo = toEditInfo(cfg);

        // Create beveled panel
        Group group = new Group(parent, SWT.SHADOW_ETCHED_IN);
        group.setText(label);
        GridLayout gl = new GridLayout(2, false);
        gl.marginWidth = 10;
        gl.marginHeight = 10;
        group.setLayout(gl);

        // Create editors
        createEditors(group, editInfo);

        return new CfgUI(group, editInfo);
    }

    /**
     * Apply edits from the edit info tree back to the DS_Cfg object.
     */
    public static void applyEdits(DS_Cfg cfg, CfgEditInfo editInfo) {
        if (cfg == null || editInfo == null) {
            return;
        }

        for (FieldEditInfo fieldInfo : editInfo.values()) {
            try {
                Field field = fieldInfo.getField();
                field.setAccessible(true);
                Class<?> type = fieldInfo.getType();

                // Special types use editedValue directly (same order as createEditor)
                if (FontDataCfg.class.isAssignableFrom(type) ||
                    RectangleCfg.class.isAssignableFrom(type)) {
                    Object editedValue = fieldInfo.getEditedValue();
                    field.set(cfg, editedValue);
                } else if (fieldInfo.isNested() && fieldInfo.getNestedInfo() != null) {
                    // Generic nested: recursively apply
                    Object nestedObj = field.get(cfg);
                    if (nestedObj instanceof DS_Cfg nestedCfg) {
                        applyEdits(nestedCfg, fieldInfo.getNestedInfo());
                    }
                } else {
                    // Standard types: apply edited value directly
                    Object editedValue = fieldInfo.getEditedValue();
                    field.set(cfg, editedValue);
                }
            } catch (IllegalAccessException e) {
                log.error("Cannot set field {}: {}", fieldInfo.getFieldName(), e.getMessage());
            }
        }
    }
}
