# Versioner Phase 1: Root Management Specification

## Table of Contents

- [1. Overview](#1-overview)
- [2. Architecture](#2-architecture)
  - [2.1 Server Side](#21-server-side)
  - [2.2 Client Side](#22-client-side)
  - [2.3 Communication Flow](#23-communication-flow)
- [3. Components](#3-components)
  - [3.1 Versioner Server Headless Service](#31-versioner-server-headless-service)
  - [3.2 VersionerLib (VL)](#32-versionerlib-vl)
  - [3.3 VersionerServerSubapp](#33-versionerserversubapp)
  - [3.4 VersionerControlTest](#34-versionercontroltest)
- [4. Java Class Architecture](#4-java-class-architecture)
  - [4.1 Server Side Classes](#41-server-side-classes)
  - [4.2 Shared Classes (VersionerLib)](#42-shared-classes-versionerlib)
  - [4.3 Client Side Classes](#43-client-side-classes)
- [5. Database Schema](#5-database-schema)
- [6. Phase 1 Scope](#6-phase-1-scope)
  - [6.1 Included Functionality](#61-included-functionality)
  - [6.2 Excluded from Phase 1](#62-excluded-from-phase-1)
- [7. Testing Strategy](#7-testing-strategy)

---

## 1. Overview

Phase 1 establishes the foundational architecture for the Versioner system. The primary goal is to prove clean separation between layers and enable headless testing.

**Key Principles:**

1. **Layer Separation:** Clear boundaries between GUI, business logic, and data access
2. **Headless Testing:** All functionality testable without GUI
3. **Efficient Local Communication:** GUI components use direct Java calls to avoid HTTP overhead
4. **HTTP for Remote:** Client-server communication always uses HTTP/JSON

Phase 1 implements only the most basic functionality: creating and listing file roots. No file uploads, no version history, no file scanning. This minimal scope proves the architecture works before building complex features.

---

## 2. Architecture

### 2.1 Server Side

The server runs on **Machine A** and consists of two components operating in the same process:

```
┌─────────────────────────────────────────────┐
│           Machine A (Server)                │
│                                             │
│  ┌──────────────────────────────────────┐  │
│  │      VersionerServerSubapp (GUI)           │  │
│  │  - Monitoring frames                 │  │
│  │  - Shows list of roots               │  │
│  └────────────┬─────────────────────────┘  │
│               │ Direct Java calls           │
│               ↓                             │
│  ┌──────────────────────────────────────┐  │
│  │  Versioner Server Headless Service   │  │
│  │  - HTTP server (port 8090)           │  │
│  │  - Endpoints: POST/GET /api/roots    │  │
│  │  - Manual SQL to PostgreSQL          │  │
│  └────────────┬─────────────────────────┘  │
│               │                             │
│               ↓ Manual SQL queries          │
│  ┌──────────────────────────────────────┐  │
│  │        PostgreSQL Database           │  │
│  │  - file_roots table                  │  │
│  └──────────────────────────────────────┘  │
└─────────────────────────────────────────────┘
```

**Key Design Decision:** The GUI (VersionerServerSubapp) calls the Headless Service directly via Java method calls, not HTTP. This eliminates HTTP marshaling overhead for local operations while keeping the Headless Service pure and testable.

### 2.2 Client Side

The client can run on **Machine B** (or anywhere with network access to the server):

```
┌─────────────────────────────────────────────┐
│        Machine B (Client)                   │
│                                             │
│  ┌──────────────────────────────────────┐  │
│  │   VersionerControlTest (CLI)         │  │
│  │   - create-root command              │  │
│  │   - list-roots command               │  │
│  └────────────┬─────────────────────────┘  │
│               │ Uses VersionerLib           │
│               ↓                             │
│  ┌──────────────────────────────────────┐  │
│  │      VersionerLib (VL)               │  │
│  │  - HTTP client                       │  │
│  │  - JSON <-> Java conversion          │  │
│  └────────────┬─────────────────────────┘  │
└───────────────┼─────────────────────────────┘
                │
                │ HTTP over network
                ↓
         Versioner Server (Machine A)
```

**Key Design Decision:** The client ALWAYS uses HTTP communication via VersionerLib. This tests the full remote client-server flow, including JSON serialization, HTTP transport, and error handling.

### 2.3 Communication Flow

**Local (GUI to Headless Service):**
```
VersionerServerSubapp.someAction()
    → headlessService.createRoot(...)  // Direct Java call
    → SQL execution
    → return FileRoot object
```

**Remote (Client to Server):**
```
VersionerControlTest: create-root command
    → versionerLib.createRoot(...)
    → HTTP POST with JSON payload
    → Server: VL deserializes JSON → Java object
    → headlessService.createRoot(...)
    → SQL execution
    → return FileRoot object
    → Server: VL serializes → JSON response
    → Client: VL deserializes → Java object
```

---

## 3. Components

### 3.1 Versioner Server Headless Service

**Purpose:** Core business logic and data access. Exposes HTTP API for remote clients.

**Responsibilities:**
- Accept HTTP requests (create root, list roots)
- Use VersionerLib to process JSON payloads
- Execute manual SQL queries against PostgreSQL
- Return responses as Java objects (VL handles JSON serialization)

**Key Properties:**
- Zero GUI dependencies
- Can run embedded (with VersionerServerSubapp) or standalone
- Stateless - all state in database

**Technology Stack:**
- Java HTTP server (to be determined: `com.sun.net.httpserver.HttpServer` or other)
- JDBC for PostgreSQL access
- SLF4J/Logback for logging
- Uses DS_Cfg pattern for entity classes

### 3.2 VersionerLib (VL)

**Purpose:** Shared library for HTTP communication and JSON/Java conversion.

**Server-Side Responsibilities:**
- Utilities for parsing incoming HTTP requests
- JSON → Java object deserialization
- Java object → JSON serialization for responses

**Client-Side Responsibilities:**
- HTTP client API: `createRoot(...)`, `listRoots()`
- Java object → JSON serialization for requests
- JSON → Java object deserialization for responses

**Shared:**
- Entity classes: `FileRoot` with `@DS_ORM` annotations
- Based on DS_ORM patterns

**Technology Stack:**
- Jackson for JSON processing
- HTTP client library (to be determined)
- DS_ORM for annotations

### 3.3 VersionerServerSubapp

**Purpose:** GUI for server monitoring and administration.

**Responsibilities:**
- Display list of file roots in a frame
- Provide UI to create new roots (optional in Phase 1, can be command-line only)
- Show Headless Service status
- Standard japp subapp integration (menus, toolbar, etc.)

**Key Properties:**
- Calls Headless Service via direct Java method calls (not HTTP)
- Implements `Subapp` interface
- Uses japp frame system (`ContentFrame`)
- May implement `DS_SingleRowCfg` for persistence

**Technology Stack:**
- japp framework (BaseApp, Subapp, ContentFrame)
- SWT for UI
- Direct reference to Headless Service instance

### 3.4 VersionerControlTest

**Purpose:** CLI client for testing and automation.

**Responsibilities:**
- Execute commands from command line
- Use VersionerLib to communicate with server
- Display results to console
- Enable automated testing scripts

**Commands:**
```
create-root --name <name> --description <desc> --include <patterns> 
            --exclude <patterns> --excludeDirs <dirs>
list-roots
```

**Key Properties:**
- Standalone Java application (has `main()`)
- Console output only
- Uses VersionerLib for all server communication (HTTP)
- Command-line: `--server <url>` to specify server location

**Technology Stack:**
- Standard Java (no GUI)
- VersionerLib for HTTP communication
- Command-line argument parsing

---

## 4. Java Class Architecture

### 4.1 Server Side Classes

#### 4.1.1 Versioner Server Headless Service

**Package:** `com.sodol.versioner.server`

```java
/**
 * Core headless service for Versioner server.
 * Handles HTTP requests, business logic, and database access.
 * Can run embedded (with GUI) or standalone.
 */
public class VersionerServerHeadlessService {
    
    private final VersionerConfig config;
    private final Connection dbConnection;
    private HttpServer httpServer;
    
    /**
     * Constructor for embedded mode (called by VersionerServerSubapp)
     */
    public VersionerServerHeadlessService(VersionerConfig config);
    
    /**
     * Start HTTP server (for remote clients)
     */
    public void startHttpServer(int port);
    
    /**
     * Stop HTTP server
     */
    public void stopHttpServer();
    
    /**
     * Create a file root (called directly by GUI or via HTTP)
     */
    public FileRoot createRoot(String name, String description, 
                               String includePatterns, String excludePatterns, 
                               String excludeDirs);
    
    /**
     * List all file roots (called directly by GUI or via HTTP)
     */
    public List<FileRoot> listRoots();
    
    /**
     * Initialize database connection
     */
    private void initDatabase();
    
    /**
     * Execute SQL INSERT for new root
     */
    private FileRoot insertRoot(FileRoot root);
    
    /**
     * Execute SQL SELECT for all roots
     */
    private List<FileRoot> queryAllRoots();
    
    /**
     * Cleanup resources
     */
    public void shutdown();
}
```

```java
/**
 * Configuration for Versioner server
 */
public class VersionerConfig implements DS_SingleRowCfg {
    
    @DS_ORM
    private String dbUrl;
    
    @DS_ORM
    private String dbUser;
    
    @DS_ORM
    private String dbPassword;
    
    @DS_ORM
    private int httpPort;
    
    @DS_ORM
    private boolean autoStartHttpServer;
    
    // Getters/setters
}
```

```java
/**
 * HTTP request handlers
 */
class VersionerHttpHandlers {
    
    private final VersionerServerHeadlessService service;
    
    public VersionerHttpHandlers(VersionerServerHeadlessService service);
    
    /**
     * Handle POST /api/roots
     */
    void handleCreateRoot(HttpExchange exchange);
    
    /**
     * Handle GET /api/roots
     */
    void handleListRoots(HttpExchange exchange);
}
```

#### 4.1.2 VersionerServerSubapp

**Package:** `com.sodol.versioner.subapp`

```java
/**
 * japp subapp for Versioner server monitoring
 */
public class VersionerServerSubapp implements Subapp {
    
    private App app;
    private VersionerServerHeadlessService headlessService;
    private VersionerMonitorFrame monitorFrame;
    private VersionerConfig config;
    
    @Override
    public void init(App app);
    
    @Override
    public String getName();
    
    @Override
    public void shutdown();
    
    /**
     * Get the headless service instance
     */
    public VersionerServerHeadlessService getHeadlessService();
    
    /**
     * Start the headless service
     */
    public void startService();
    
    /**
     * Stop the headless service
     */
    public void stopService();
}
```

```java
/**
 * Monitoring frame showing roots and service status
 */
public class VersionerMonitorFrame extends ContentFrame {
    
    private final VersionerServerSubapp subapp;
    private Table rootsTable;
    private Label statusLabel;
    
    public VersionerMonitorFrame(VersionerServerSubapp subapp);
    
    @Override
    public void createContent();
    
    @Override
    public String getTitle();
    
    @Override
    public void handleCloseRequest();
    
    @Override
    public PanelName getDefaultPanel();
    
    /**
     * Refresh roots list from headless service
     */
    public void refreshRoots();
    
    /**
     * Update service status display
     */
    public void updateStatus();
}
```

### 4.2 Shared Classes (VersionerLib)

**Package:** `com.sodol.versioner.lib`

```java
/**
 * Shared library for Versioner HTTP communication.
 * Used by both clients (to make requests) and server (to process requests).
 */
public class VersionerLib {
    
    private final String serverUrl;
    
    /**
     * Constructor for client usage
     */
    public VersionerLib(String serverUrl);
    
    /**
     * Create a file root (client-side API)
     */
    public FileRoot createRoot(String name, String description,
                               String includePatterns, String excludePatterns,
                               String excludeDirs);
    
    /**
     * List all file roots (client-side API)
     */
    public List<FileRoot> listRoots();
    
    /**
     * Server-side: Parse HTTP request and deserialize JSON to CreateRootRequest
     */
    public static CreateRootRequest parseCreateRootRequest(InputStream requestBody);
    
    /**
     * Server-side: Serialize FileRoot to JSON for HTTP response
     */
    public static String serializeFileRoot(FileRoot root);
    
    /**
     * Server-side: Serialize list of FileRoot to JSON for HTTP response
     */
    public static String serializeFileRootList(List<FileRoot> roots);
}
```

```java
/**
 * Entity class representing a file root.
 * Used by both client and server via VersionerLib.
 */
public class FileRoot implements DS_Cfg {
    
    @DS_ORM
    private Integer id;
    
    @DS_ORM
    private String name;
    
    @DS_ORM
    private String description;
    
    @DS_ORM
    private String includePatterns;
    
    @DS_ORM
    private String excludePatterns;
    
    @DS_ORM
    private String excludeDirs;
    
    @DS_ORM
    private Instant createdAt;
    
    // Constructors, getters, setters
}
```

```java
/**
 * Request payload for creating a root
 */
public class CreateRootRequest {
    
    private String name;
    private String description;
    private String includePatterns;
    private String excludePatterns;
    private String excludeDirs;
    
    // Constructors, getters, setters
}
```

```java
/**
 * Response payload containing a FileRoot
 */
public class FileRootResponse {
    
    private FileRoot root;
    private String error;
    
    // Constructors, getters, setters
}
```

```java
/**
 * Response payload containing list of FileRoots
 */
public class FileRootListResponse {
    
    private List<FileRoot> roots;
    private String error;
    
    // Constructors, getters, setters
}
```

### 4.3 Client Side Classes

**Package:** `com.sodol.versioner.client`

```java
/**
 * CLI client for testing Versioner server
 */
public class VersionerControlTest {
    
    /**
     * Main entry point
     */
    public static void main(String[] args);
    
    /**
     * Execute create-root command
     */
    private static void executeCreateRoot(VersionerLib lib, 
                                          String name, String description,
                                          String includePatterns, 
                                          String excludePatterns,
                                          String excludeDirs);
    
    /**
     * Execute list-roots command
     */
    private static void executeListRoots(VersionerLib lib);
    
    /**
     * Parse command-line arguments
     */
    private static CommandLineArgs parseArgs(String[] args);
    
    /**
     * Print usage information
     */
    private static void printUsage();
}
```

```java
/**
 * Parsed command-line arguments
 */
class CommandLineArgs {
    
    private String serverUrl;
    private String command;
    private Map<String, String> parameters;
    
    // Constructors, getters, setters
}
```

---

## 5. Database Schema

Phase 1 implements only the `file_roots` table from the Versioner Requirements Specification.

```sql
CREATE TABLE file_roots (
    id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    description TEXT,
    include_patterns TEXT,
    exclude_patterns TEXT,
    exclude_dirs TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Index for lookups by name
CREATE INDEX idx_file_roots_name ON file_roots(name);
```

**Column Descriptions:**

| Column | Type | Purpose |
|--------|------|---------|
| `id` | serial | Primary key, auto-increment, immutable |
| `name` | varchar(50) | Logical name like "project_docs" |
| `description` | text | Human-readable description |
| `include_patterns` | text | Comma-separated globs: `*.txt,*.md` |
| `exclude_patterns` | text | Comma-separated globs: `*.tmp,~$*` |
| `exclude_dirs` | text | Comma-separated: `.git,node_modules` |
| `created_at` | timestamp | When root was created |

**Notes:**
- The `file_entries` table from the full specification is NOT implemented in Phase 1
- All SQL queries are written manually (no ORM)
- Connection pooling to be determined during implementation

---

## 6. Phase 1 Scope

### 6.1 Included Functionality

**Server Side:**
- HTTP server accepting requests on configurable port
- Two endpoints:
  - `POST /api/roots` - Create new file root
  - `GET /api/roots` - List all file roots
- Manual SQL queries to PostgreSQL
- VersionerServerSubapp with monitoring frame showing roots list
- Service start/stop controls in GUI

**Client Side:**
- VersionerLib HTTP client library
- JSON serialization/deserialization
- VersionerControlTest CLI with two commands:
  - `create-root` with parameters
  - `list-roots`

**Database:**
- `file_roots` table creation
- INSERT and SELECT operations

**Testing:**
- Ability to run VersionerControlTest against local or remote server
- Verify HTTP communication works
- Verify JSON conversion works
- Verify database persistence works

### 6.2 Excluded from Phase 1

The following are explicitly OUT OF SCOPE for Phase 1:

- File uploads and storage
- `file_entries` table
- File content storage (`bytea` column)
- Version history
- File scanning and change detection
- Real-time notifications (WebSocket/SSE)
- Reconnect synchronization
- Download/pull operations
- Batch comparison API
- Authentication/authorization
- Multiple client support
- Connection state management
- File pattern matching implementation
- Any client GUI (only CLI)

Phase 1 proves the architecture. Future phases will add file operations incrementally.

---

## 7. Testing Strategy

Phase 1 enables comprehensive testing without GUI:

**Unit Testing:**
- Test SQL query generation
- Test JSON serialization/deserialization
- Test FileRoot entity validation

**Integration Testing:**
```bash
# Start server on localhost:8090
# Run VersionerControlTest against it

# Test 1: Create root
java -cp ... VersionerControlTest --server http://localhost:8090 \
    create-root --name test_root --include "*.txt" --exclude "*.tmp"

# Test 2: List roots (should show test_root)
java -cp ... VersionerControlTest --server http://localhost:8090 \
    list-roots

# Test 3: Create another root
java -cp ... VersionerControlTest --server http://localhost:8090 \
    create-root --name another_root --description "Test root 2"

# Test 4: List roots again (should show both)
java -cp ... VersionerControlTest --server http://localhost:8090 \
    list-roots
```

**GUI Testing:**
- Start VersionerServerSubapp
- Verify monitoring frame shows roots from database
- Use VersionerControlTest to create root
- Verify GUI updates (may require manual refresh in Phase 1)

**Network Testing:**
- Run server on Machine A
- Run VersionerControlTest on Machine B
- Verify HTTP communication across network
- Test error handling for network failures

**Success Criteria:**
1. VersionerControlTest can create roots and see them in list
2. VersionerServerSubapp shows same roots as VersionerControlTest
3. Database contains correct data after operations
4. Server logs show HTTP requests and SQL queries
5. Client logs show HTTP responses
6. Clean separation: Headless Service has zero GUI dependencies
7. All tests pass headless (no GUI required)

---

## Appendix A: Implementation Notes

**Technology Decisions Still To Be Made:**

1. **HTTP Server Library:** 
   - `com.sun.net.httpserver.HttpServer` (JDK built-in)
   - Or other lightweight HTTP server

2. **HTTP Client Library:**
   - `java.net.http.HttpClient` (JDK 11+)
   - Or other HTTP client

3. **JDBC Driver:**
   - PostgreSQL JDBC driver version

4. **Connection Pooling:**
   - HikariCP or similar
   - Or manual connection management for Phase 1 simplicity

**DS_ORM Integration:**

VersionerLib uses DS_ORM patterns for entity classes. The `@DS_ORM` annotation enables:
- Automatic JSON serialization via Jackson
- Field-level configuration persistence
- Integration with japp's configuration system

**Logging:**

Follow DS Java Guide conventions:
- Logger declaration: `private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());`
- Log levels: TRACE for I/O (HTTP, SQL), DEBUG for logic
- Log files: `logs/<full.package.ClassName>/<ClassName>_running_<PID>.log`

**Command-Line Arguments:**

- Server: `--wd <working_directory> [--port 8090] [--db-url jdbc:postgresql://...]`
- Client: `--server <url> <command> [command-args]`

All paths relative to working directory specified by `--wd`.
