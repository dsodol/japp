package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Generate a PNG icon from text.
 */
public class GenerateIconTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "generate_icon"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", EnvToolPaths.PATH_DESCRIPTION + ". A relative 'output' is resolved against it");

        ObjectNode textProp = props.putObject("text");
        textProp.put("type", "string");
        textProp.put("description", "Text to render (1-4 characters, e.g., 'DS', 'FW')");

        ObjectNode outputProp = props.putObject("output");
        outputProp.put("type", "string");
        outputProp.put("description", "Output PNG file path");

        ObjectNode sizeProp = props.putObject("size");
        sizeProp.put("type", "integer");
        sizeProp.put("description", "Icon size in pixels (default: 256)");

        ObjectNode bgColorProp = props.putObject("bg_color");
        bgColorProp.put("type", "string");
        bgColorProp.put("description", "Background color as hex (default: #4A90D9)");

        ObjectNode textColorProp = props.putObject("text_color");
        textColorProp.put("type", "string");
        textColorProp.put("description", "Text color as hex (default: #FFFFFF)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("text").add("output");

        return new ToolSchema("generate_icon",
            "Generates a PNG icon from text. Creates a square image with centered text on colored background.",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    private final SandboxRegistry registry;

    public GenerateIconTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Project root path")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Text to render (1-4 characters)")
    private String text;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Output PNG file path")
    private String output;

    @JsonProperty
    @JsonPropertyDescription("Icon size in pixels (default: 256)")
    private Integer size;

    @JsonProperty
    @JsonPropertyDescription("Background color as hex (default: #4A90D9)")
    private String bg_color;

    @JsonProperty
    @JsonPropertyDescription("Text color as hex (default: #FFFFFF)")
    private String text_color;

    @Override
    public ToolResult run() {
        int iconSize = size != null ? size : 256;
        String bgColor = bg_color != null ? bg_color : "#4A90D9";
        String textColor = text_color != null ? text_color : "#FFFFFF";

        log.trace("generate_icon: text={}, output={}, size={}", text, output, iconSize);

        try {
            Path workingDir = EnvToolPaths.projectDir(registry, path);
            Path outPath = EnvToolPaths.file(registry, workingDir, output);

            Color bg = Color.decode(bgColor);
            Color fg = Color.decode(textColor);

            BufferedImage image = new BufferedImage(iconSize, iconSize, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();

            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

            // Fill background
            g.setColor(bg);
            g.fillRect(0, 0, iconSize, iconSize);

            // Calculate font size
            int fontSize = iconSize * 2 / 3;
            Font font = new Font("Arial", Font.BOLD, fontSize);
            g.setFont(font);

            FontMetrics fm = g.getFontMetrics();
            int textWidth = fm.stringWidth(text);
            if (textWidth > iconSize * 0.9) {
                fontSize = (int) (fontSize * (iconSize * 0.9 / textWidth));
                font = new Font("Arial", Font.BOLD, fontSize);
                g.setFont(font);
                fm = g.getFontMetrics();
            }

            // Center text
            int x = (iconSize - fm.stringWidth(text)) / 2;
            int y = (iconSize - fm.getHeight()) / 2 + fm.getAscent();

            g.setColor(fg);
            g.drawString(text, x, y);
            g.dispose();

            // Write file
            Files.createDirectories(outPath.getParent());
            ImageIO.write(image, "PNG", outPath.toFile());

            log.info("Generated icon: {} ({}x{} px)", outPath, iconSize, iconSize);
            notifyExecuted();
            return ToolResult.success("Generated icon: " + output + " (" + iconSize + "x" + iconSize + " px)");

        } catch (NumberFormatException e) {
            return ToolResult.error("Invalid color format. Use hex like #4A90D9. Error: " + e.getMessage());
        } catch (Exception e) {
            log.error("generate_icon error: {}", e.getMessage(), e);
            return ToolResult.error(EnvToolPaths.forClient(registry, "generate_icon error: " + e.getMessage()));
        }
    }
}
