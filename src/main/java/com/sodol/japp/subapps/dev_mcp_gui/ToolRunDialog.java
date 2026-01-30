package com.sodol.japp.subapps.dev_mcp_gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.*;

/**
 * Dialog that auto-generates a form from a tool's JSON Schema inputSchema.
 * Executes the tool and logs the result.
 */
public class ToolRunDialog extends Dialog {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ToolSchema schema;
    private final McpContext ctx;

    public ToolRunDialog(Shell parent, ToolSchema schema, McpContext ctx) {
        super(parent, SWT.DIALOG_TRIM | SWT.RESIZE | SWT.APPLICATION_MODAL);
        this.schema = schema;
        this.ctx = ctx;
    }

    public void open() {
        Shell shell = new Shell(getParent(), getStyle());
        shell.setText("Run: " + schema.name());
        shell.setLayout(new GridLayout(2, false));
        shell.setSize(500, 400);

        // Parse the inputSchema
        JsonNode inputSchema = schema.inputSchema();
        JsonNode properties = inputSchema != null ? inputSchema.get("properties") : null;
        JsonNode requiredNode = inputSchema != null ? inputSchema.get("required") : null;
        Set<String> required = new HashSet<>();
        if (requiredNode != null && requiredNode.isArray()) {
            for (JsonNode r : requiredNode) {
                required.add(r.asText());
            }
        }

        // Generate form fields
        Map<String, Control> fields = new LinkedHashMap<>();
        if (properties != null && properties.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = properties.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                String name = entry.getKey();
                JsonNode propSchema = entry.getValue();
                String type = propSchema.path("type").asText("string");
                String description = propSchema.path("description").asText("");
                boolean isRequired = required.contains(name);

                // Label
                String labelText = name + (isRequired ? " *" : "") + ":";
                Label label = new Label(shell, SWT.NONE);
                label.setText(labelText);
                label.setToolTipText(description);

                // Widget based on type
                Control field = createFieldForType(shell, type, propSchema);
                field.setToolTipText(description);
                fields.put(name, field);
            }
        }

        // Separator
        Label sep = new Label(shell, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        // Buttons
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false, 2, 1));
        buttonBar.setLayout(new GridLayout(2, false));

        Button runBtn = new Button(buttonBar, SWT.PUSH);
        runBtn.setText("Run");
        runBtn.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        runBtn.addListener(SWT.Selection, e -> {
            ObjectNode params = buildParams(fields, properties);
            executeTool(params);
            shell.close();
        });

        Button cancelBtn = new Button(buttonBar, SWT.PUSH);
        cancelBtn.setText("Cancel");
        cancelBtn.addListener(SWT.Selection, e -> shell.close());

        shell.setDefaultButton(runBtn);
        shell.open();

        Display display = getParent().getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    private Control createFieldForType(Shell shell, String type, JsonNode propSchema) {
        // Check for enum
        JsonNode enumNode = propSchema.get("enum");
        if (enumNode != null && enumNode.isArray()) {
            Combo combo = new Combo(shell, SWT.READ_ONLY | SWT.DROP_DOWN);
            combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            for (JsonNode val : enumNode) {
                combo.add(val.asText());
            }
            if (combo.getItemCount() > 0) {
                combo.select(0);
            }
            return combo;
        }

        return switch (type) {
            case "boolean" -> {
                Button checkbox = new Button(shell, SWT.CHECK);
                checkbox.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));
                // Check for default
                JsonNode defaultVal = propSchema.get("default");
                if (defaultVal != null) {
                    checkbox.setSelection(defaultVal.asBoolean(false));
                }
                yield checkbox;
            }
            case "integer", "number" -> {
                Text text = new Text(shell, SWT.BORDER);
                text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
                JsonNode defaultVal = propSchema.get("default");
                if (defaultVal != null) {
                    text.setText(defaultVal.asText());
                }
                yield text;
            }
            default -> {
                // String and anything else
                Text text = new Text(shell, SWT.BORDER);
                text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
                JsonNode defaultVal = propSchema.get("default");
                if (defaultVal != null) {
                    text.setText(defaultVal.asText());
                }
                yield text;
            }
        };
    }

    private ObjectNode buildParams(Map<String, Control> fields, JsonNode properties) {
        ObjectNode params = JSON.createObjectNode();

        for (Map.Entry<String, Control> entry : fields.entrySet()) {
            String name = entry.getKey();
            Control control = entry.getValue();
            JsonNode propSchema = properties.get(name);
            String type = propSchema != null ? propSchema.path("type").asText("string") : "string";

            if (control instanceof Button checkbox) {
                // boolean
                params.put(name, checkbox.getSelection());
            } else if (control instanceof Combo combo) {
                String text = combo.getText();
                if (!text.isEmpty()) {
                    params.put(name, text);
                }
            } else if (control instanceof Text textField) {
                String text = textField.getText().trim();
                if (!text.isEmpty()) {
                    switch (type) {
                        case "integer" -> {
                            try {
                                params.put(name, Integer.parseInt(text));
                            } catch (NumberFormatException e) {
                                params.put(name, text);
                            }
                        }
                        case "number" -> {
                            try {
                                params.put(name, Double.parseDouble(text));
                            } catch (NumberFormatException e) {
                                params.put(name, text);
                            }
                        }
                        default -> params.put(name, text);
                    }
                }
            }
        }

        return params;
    }

    private void executeTool(ObjectNode params) {
        log.info("Running tool '{}' with params: {}", schema.name(), params);
        try {
            ToolResult result = ctx.callTool(schema.name(), params);
            if (result.success()) {
                log.info("Tool '{}' succeeded:\n{}", schema.name(), result.text());
            } else {
                log.error("Tool '{}' failed:\n{}", schema.name(), result.text());
            }
        } catch (Exception e) {
            log.error("Tool '{}' threw exception: {}", schema.name(), e.getMessage(), e);
        }
    }
}
