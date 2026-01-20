# Versioner Phase 1: Root Management Specification

> **NOTE: This is a GREENFIELD project.** There is no existing system, no legacy data, no migration concerns. We are building from scratch.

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
- [4. Database Schema](#4-database-schema)
- [5. Phase 1 Scope](#5-phase-1-scope)
  - [5.1 Included Functionality](#51-included-functionality)
  - [5.2 Excluded from Phase 1](#52-excluded-from-phase-1)
- [6. Testing Strategy](#6-testing-strategy)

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
│  │  - Endpoints: POST/GET/PUT /api/roots│  │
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
create-root --name <n> --description <desc> --ignore <patterns>
update-root --id <id> --name <n> --description <desc> --ignore <patterns>
create-root --name <n> --description <desc> --ignore <patterns>
update-root --id <id> --name <n> --description <desc> --ignore <patterns>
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

## 4. Database Schema

Phase 1 implements only the `file_roots` table from the Versioner Requirements Specification.

```sql
CREATE TABLE file_roots (
    id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    description TEXT,
    ignore TEXT,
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
| `ignore` | text | Comma-separated patterns: `*.tmp, ~$*, .git/, node_modules/` |
| `created_at` | timestamp | When root was created |

**Ignore Pattern Format:**

The `ignore` field contains comma-separated patterns specifying which files/directories to exclude from synchronization.

**Syntax:**
- **Wildcard matching:** `*.tmp` matches all .tmp files
- **Directory marker:** Trailing slash indicates directory: `.git/` excludes the .git directory
- **Path patterns:** `logs/*.log` matches .log files in logs directory
- **Multiple patterns:** Separated by commas with optional whitespace: `*.tmp, *.bak, .git/`

**Parsing Rules:**
1. Split by comma
2. Trim whitespace from each pattern
3. Filter out empty patterns
4. Patterns with trailing `/` are treated as directories

**Example patterns:**
```
*.tmp, ~$*, .DS_Store                    # Temp and OS files
.git/, .svn/, node_modules/              # Version control and dependencies
*.class, *.jar, target/, out/            # Java build artifacts
*.tmp, *.bak, *.log, .idea/, *.iml       # Development files
```

**Default behavior:** If `ignore` is empty or null, all files are included (no filtering).

**Notes:**
- The `file_entries` table from the full specification is NOT implemented in Phase 1
- All SQL queries are written manually (no ORM)
- Connection pooling to be determined during implementation

---

## 5. Phase 1 Scope

### 5.1 Included Functionality

**Server Side:**
- HTTP server accepting requests on configurable port
- Three endpoints:
  - `POST /api/roots` - Create new file root
  - `GET /api/roots` - List all file roots
  - `PUT /api/roots/{id}` - Update existing file root
- Manual SQL queries to PostgreSQL
- VersionerServerSubapp with monitoring frame showing roots list
- Service start/stop controls in GUI

**Client Side:**
- VersionerLib HTTP client library
- JSON serialization/deserialization
- VersionerControlTest CLI with three commands:
  - `create-root` with parameters
  - `list-roots`
  - `update-root` with parameters

**Database:**
- `file_roots` table creation
- INSERT, SELECT, and UPDATE operations

**Testing:**
- Ability to run VersionerControlTest against local or remote server
- Verify HTTP communication works
- Verify JSON conversion works
- Verify database persistence works

### 5.2 Excluded from Phase 1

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

## 6. Testing Strategy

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
    create-root --name test_root --ignore "*.tmp, *.bak"

# Test 2: List roots (should show test_root)
java -cp ... VersionerControlTest --server http://localhost:8090 \
    list-roots

# Test 3: Create another root
java -cp ... VersionerControlTest --server http://localhost:8090 \
    create-root --name another_root --description "Test root 2"

# Test 4: List roots again (should show both)
java -cp ... VersionerControlTest --server http://localhost:8090 \
    list-roots

# Test 5: Update a root
java -cp ... VersionerControlTest --server http://localhost:8090 \
    update-root --id 1 --name test_root --description "Updated description" \
    --ignore "*.tmp, *.log, .git/"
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
