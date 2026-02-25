package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores backend registrations for proxy mode.
 *
 * <p>Supports two modes:</p>
 * <ul>
 *   <li><b>Persistent mode:</b> Pass a working directory to persist registrations
 *       to {@code data_runtime/mcp_proxy_registrations.json}</li>
 *   <li><b>In-memory mode:</b> Pass null for working directory. Registrations
 *       are kept in memory only and lost on restart.</li>
 * </ul>
 *
 * <p>On proxy startup, registrations are loaded from file (if persistent) and
 * contexts are recreated with ForwardingTools. Tools are available immediately
 * even if backends are not yet running.</p>
 */
public class ProxyRegistrationStore {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper JSON = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final Path filePath;
    private final Map<String, Registration> registrations = new ConcurrentHashMap<>();

    /**
     * A context with its tools.
     *
     * @param name  Context name ("" for default, "foo" for /foo/mcp)
     * @param tools Tool schemas in this context
     */
    public record ContextData(String name, List<ToolSchemaData> tools) {}

    /**
     * A backend registration.
     *
     * @param name         Backend name (becomes context path /{name}/mcp)
     * @param address      Backend host:port (e.g., "localhost:43877")
     * @param contexts     Contexts with their tool schemas
     * @param registeredAt When the backend registered
     */
    public record Registration(
        String name,
        String address,
        List<ContextData> contexts,
        Instant registeredAt
    ) {}

    /**
     * Tool schema data for JSON serialization.
     * Mirrors ToolSchema but with raw JsonNode for inputSchema.
     */
    public record ToolSchemaData(
        String name,
        String description,
        JsonNode inputSchema
    ) {
        public static ToolSchemaData from(ToolSchema schema) {
            return new ToolSchemaData(schema.name(), schema.description(), schema.inputSchema());
        }

        public ToolSchema toToolSchema() {
            return new ToolSchema(name, description, inputSchema);
        }
    }

    /**
     * Create a registration store.
     *
     * @param configDirectory The config directory, or null for in-memory mode
     * @param registrationsFileName The filename for registrations (e.g., "mayak_proxy_registrations.json")
     */
    public ProxyRegistrationStore(Path configDirectory, String registrationsFileName) {
        this.filePath = configDirectory != null
            ? configDirectory.resolve(registrationsFileName)
            : null;
    }

    /**
     * Save a registration.
     * Persists to disk after saving.
     */
    public void save(String name, Registration registration) {
        registrations.put(name, registration);
        persist();
        int totalTools = registration.contexts().stream()
            .mapToInt(c -> c.tools().size())
            .sum();
        log.info("Saved registration: {} at {} with {} contexts, {} tools",
            name, registration.address(), registration.contexts().size(), totalTools);
    }

    /**
     * Remove a registration.
     * Persists to disk after removing.
     */
    public void remove(String name) {
        if (registrations.remove(name) != null) {
            persist();
            log.info("Removed registration: {}", name);
        }
    }

    /**
     * Get a registration by name.
     */
    public Registration get(String name) {
        return registrations.get(name);
    }

    /**
     * Get all registrations.
     */
    public Map<String, Registration> getAll() {
        return Collections.unmodifiableMap(registrations);
    }

    /**
     * Load registrations from file.
     * Called on proxy startup. Returns empty map in in-memory mode.
     *
     * @return The loaded registrations (also stored internally)
     */
    public Map<String, Registration> load() {
        registrations.clear();

        if (filePath == null) {
            log.trace("In-memory mode, no registrations to load");
            return registrations;
        }

        if (!Files.exists(filePath)) {
            log.trace("No registration file found at {}", filePath);
            return registrations;
        }

        try {
            String content = Files.readString(filePath);
            JsonNode root = JSON.readTree(content);

            if (root.isObject()) {
                for (Map.Entry<String, JsonNode> entry : root.properties()) {
                    try {
                        Registration reg = JSON.treeToValue(entry.getValue(), Registration.class);
                        registrations.put(entry.getKey(), reg);
                    } catch (Exception e) {
                        log.error("Failed to parse registration '{}': {}", entry.getKey(), e.getMessage(), e);
                    }
                }
            }

            log.info("Loaded {} registrations from {}", registrations.size(), filePath);

        } catch (IOException e) {
            log.error("Failed to load registrations from {}: {}", filePath, e.getMessage(), e);
        }

        return registrations;
    }

    /**
     * Persist registrations to file.
     * No-op in in-memory mode.
     */
    private void persist() {
        if (filePath == null) return;

        try {
            Files.createDirectories(filePath.getParent());
            String content = JSON.writeValueAsString(registrations);
            Files.writeString(filePath, content);
            log.trace("Persisted {} registrations to {}", registrations.size(), filePath);
        } catch (IOException e) {
            log.error("Failed to persist registrations to {}: {}", filePath, e.getMessage());
        }
    }
}
