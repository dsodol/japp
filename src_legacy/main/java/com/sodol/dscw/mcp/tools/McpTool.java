package com.sodol.dscw.mcp.tools;

import java.util.function.Consumer;

/**
 * Abstract base class for MCP tools.
 *
 * <h2>What is an MCP Tool?</h2>
 * An MCP tool is an execution unit callable via the Model Context Protocol.
 * It receives JSON arguments, performs an action, and returns a text result.
 *
 * <h2>Creating a Tool</h2>
 * <ol>
 *   <li>Create a class extending {@code McpTool}</li>
 *   <li>Declare parameter fields with {@code @JsonProperty} annotations</li>
 *   <li>Implement {@link #run()} to perform the tool's action</li>
 *   <li>Implement {@link #getToolName()} to return the tool's name</li>
 *   <li>Provide a {@code public static ToolSchema schema()} method</li>
 *   <li>Constructor receives dependencies and optional callback</li>
 * </ol>
 *
 * <h2>Example Tool</h2>
 * <pre>{@code
 * public class EchoTool extends McpTool {
 *
 *     private static final ObjectMapper JSON = new ObjectMapper();
 *
 *     @JsonProperty(required = true)
 *     @JsonPropertyDescription("The message to echo back")
 *     private String message;
 *
 *     public static ToolSchema schema() {
 *         ObjectNode props = JSON.createObjectNode();
 *         ObjectNode messageProp = props.putObject("message");
 *         messageProp.put("type", "string");
 *         messageProp.put("description", "The message to echo back");
 *
 *         ObjectNode inputSchema = JSON.createObjectNode();
 *         inputSchema.put("type", "object");
 *         inputSchema.set("properties", props);
 *         inputSchema.putArray("required").add("message");
 *
 *         return new ToolSchema("echo", "Echoes back the provided message", inputSchema);
 *     }
 *
 *     public EchoTool(Consumer<McpTool> onExecuted) {
 *         super(onExecuted);
 *     }
 *
 *     @Override
 *     public String getToolName() { return "echo"; }
 *
 *     @Override
 *     public ToolResult run() {
 *         notifyExecuted();
 *         return ToolResult.success(message);
 *     }
 * }
 * }</pre>
 *
 * <h2>Schema Convention</h2>
 * By convention, every tool provides its schema via a static method:
 * <pre>{@code
 * public static ToolSchema schema() {
 *     ObjectNode props = JSON.createObjectNode();
 *
 *     ObjectNode messageProp = props.putObject("message");
 *     messageProp.put("type", "string");
 *     messageProp.put("description", "The message to echo back");
 *
 *     ObjectNode inputSchema = JSON.createObjectNode();
 *     inputSchema.put("type", "object");
 *     inputSchema.set("properties", props);
 *     inputSchema.putArray("required").add("message");
 *
 *     return new ToolSchema("echo", "Echoes back the provided message", inputSchema);
 * }
 * }</pre>
 *
 * If the schema needs runtime information (e.g., available roots for a listing tool),
 * parameters are allowed:
 * <pre>{@code
 * public static ToolSchema schema(List<String> availableRoots) { ... }
 * }</pre>
 *
 * <h2>Registering a Tool</h2>
 * Register with the server using a factory (Supplier) and schema from the tool class:
 * <pre>{@code
 * server.addTool(() -> new EchoTool(this::onToolExecuted), EchoTool.schema());
 * server.addTool(() -> new ListDirTool(registry, this::onToolExecuted), ListDirTool.schema(roots));
 * }</pre>
 *
 * <h2>File Tools</h2>
 * Tools that operate on filesystem paths should implement {@link FileTool}
 * (or the more specific {@link FileReadTool} / {@link FileWriteTool}).
 * This allows the callback to use instanceof to handle different tool categories:
 * <pre>{@code
 * private void onToolExecuted(McpTool tool) {
 *     if (tool instanceof FileWriteTool wt) {
 *         refreshUI(wt.getAffectedPaths());
 *     } else if (tool instanceof FileReadTool rt) {
 *         logAccess(rt.getAffectedPaths());
 *     }
 * }
 * }</pre>
 *
 * <h2>Execution Flow</h2>
 * <ol>
 *   <li>Client calls {@code tools/call} with tool name and arguments</li>
 *   <li>Server looks up tool by name</li>
 *   <li>Server calls factory (Supplier) to get fresh instance</li>
 *   <li>Server deserializes JSON arguments into tool fields (Jackson)</li>
 *   <li>Server calls {@link #run()}</li>
 *   <li>Tool calls {@link #notifyExecuted()} to invoke callback</li>
 *   <li>Server formats {@link ToolResult} as MCP response</li>
 * </ol>
 *
 * @see ToolSchema
 * @see ToolResult
 * @see FileTool
 * @see FileReadTool
 * @see FileWriteTool
 * @see McpServer#addTool(java.util.function.Supplier, ToolSchema)
 */
public abstract class McpTool {

    protected final Consumer<McpTool> onExecuted;

    /**
     * Construct tool with optional execution callback.
     *
     * @param onExecuted Callback to invoke after execution, or null if not needed
     */
    protected McpTool(Consumer<McpTool> onExecuted) {
        this.onExecuted = onExecuted;
    }

    /**
     * Execute the tool.
     * Parameter fields are populated by the server before this method is called.
     * Call {@link #notifyExecuted()} before returning to invoke the callback.
     *
     * @return Result with success/error status and text content
     */
    public abstract ToolResult run();

    /**
     * Return the tool's name (e.g., "list_dir", "copy_file").
     *
     * @return Tool name matching the schema name
     */
    public abstract String getToolName();

    /**
     * Notify the callback that the tool has executed.
     * Call this at the end of {@link #run()} before returning.
     * Safe to call if callback is null.
     *
     * <p>For {@link FileTool} implementations, set affected paths before calling this.
     */
    protected void notifyExecuted() {
        if (onExecuted != null) {
            onExecuted.accept(this);
        }
    }
}
