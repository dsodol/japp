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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Convert a PNG image to Windows ICO format.
 */
public class PngToIcoTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int[] ICO_SIZES = {256, 128, 64, 48, 32, 16};

    @Override
    public String getToolName() { return "png_to_ico"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", EnvToolPaths.PATH_DESCRIPTION + ". Relative 'input'/'output' are resolved against it");

        ObjectNode inputProp = props.putObject("input");
        inputProp.put("type", "string");
        inputProp.put("description", "Input PNG file path");

        ObjectNode outputProp = props.putObject("output");
        outputProp.put("type", "string");
        outputProp.put("description", "Output ICO file path (default: input path with .ico extension)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("input");

        return new ToolSchema("png_to_ico",
            "Converts a PNG image to Windows ICO format with multiple resolutions (256, 128, 64, 48, 32, 16 pixels).",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    private final SandboxRegistry registry;

    public PngToIcoTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Project root path")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Input PNG file path")
    private String input;

    @JsonProperty
    @JsonPropertyDescription("Output ICO file path (default: input path with .ico extension)")
    private String output;

    @Override
    public ToolResult run() {
        log.trace("png_to_ico: input={}, output={}", input, output);

        try {
            Path workingDir = EnvToolPaths.projectDir(registry, path);
            Path pngPath = EnvToolPaths.file(registry, workingDir, input);

            if (!Files.exists(pngPath)) {
                return ToolResult.error("Input file not found: " + input);
            }

            // Default output: same name with .ico extension
            Path icoPath;
            if (output != null) {
                icoPath = EnvToolPaths.file(registry, workingDir, output);
            } else {
                String pngName = pngPath.getFileName().toString();
                String icoName = pngName.replaceAll("(?i)\\.png$", ".ico");
                icoPath = pngPath.resolveSibling(icoName);
            }

            convertPngToIco(pngPath, icoPath);

            log.info("Converted {} to {}", pngPath, icoPath);
            notifyExecuted();
            return ToolResult.success("Converted " + pngPath.getFileName() + " to " + icoPath.getFileName() +
                " (sizes: 256, 128, 64, 48, 32, 16 px)");

        } catch (Exception e) {
            log.error("png_to_ico error: {}", e.getMessage(), e);
            return ToolResult.error(EnvToolPaths.forClient(registry, "png_to_ico error: " + e.getMessage()));
        }
    }

    private void convertPngToIco(Path pngPath, Path icoPath) throws IOException {
        BufferedImage source = ImageIO.read(pngPath.toFile());
        if (source == null) {
            throw new IOException("Could not read PNG: " + pngPath);
        }

        byte[][] pngData = new byte[ICO_SIZES.length][];
        for (int i = 0; i < ICO_SIZES.length; i++) {
            BufferedImage scaled = scaleImage(source, ICO_SIZES[i]);
            pngData[i] = imageToPngBytes(scaled);
        }

        writeIcoFile(icoPath, ICO_SIZES, pngData);
    }

    private BufferedImage scaleImage(BufferedImage source, int targetSize) {
        BufferedImage result = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int srcW = source.getWidth();
        int srcH = source.getHeight();
        int destW, destH, destX, destY;

        if (srcW == srcH) {
            destW = destH = targetSize;
            destX = destY = 0;
        } else if (srcW > srcH) {
            destW = targetSize;
            destH = (int) ((double) srcH / srcW * targetSize);
            destX = 0;
            destY = (targetSize - destH) / 2;
        } else {
            destH = targetSize;
            destW = (int) ((double) srcW / srcH * targetSize);
            destY = 0;
            destX = (targetSize - destW) / 2;
        }

        g.drawImage(source, destX, destY, destW, destH, null);
        g.dispose();
        return result;
    }

    private byte[] imageToPngBytes(BufferedImage image) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", baos);
        return baos.toByteArray();
    }

    private void writeIcoFile(Path file, int[] sizes, byte[][] pngData) throws IOException {
        ByteArrayOutputStream icoData = new ByteArrayOutputStream();
        int count = sizes.length;

        // ICONDIR header (6 bytes)
        writeShortLE(icoData, 0);     // Reserved
        writeShortLE(icoData, 1);     // Type: ICO
        writeShortLE(icoData, count); // Image count

        // Calculate offsets
        int offset = 6 + (count * 16);

        // ICONDIRENTRY for each image (16 bytes each)
        for (int i = 0; i < count; i++) {
            int size = sizes[i];
            icoData.write(size == 256 ? 0 : size);  // Width (0 = 256)
            icoData.write(size == 256 ? 0 : size);  // Height (0 = 256)
            icoData.write(0);                        // Color palette
            icoData.write(0);                        // Reserved
            writeShortLE(icoData, 1);               // Color planes
            writeShortLE(icoData, 32);              // Bits per pixel
            writeIntLE(icoData, pngData[i].length); // Image size
            writeIntLE(icoData, offset);            // Offset
            offset += pngData[i].length;
        }

        // Write PNG data
        for (byte[] data : pngData) {
            icoData.write(data);
        }

        Files.write(file, icoData.toByteArray());
    }

    private void writeShortLE(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }

    private void writeIntLE(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }
}
