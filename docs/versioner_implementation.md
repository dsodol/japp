# Versioner Implementation Documentation

## 1. Overview

Versioner is a file synchronization system consisting of:

1. **VersionerSyncServer** — A subapp that connects to PostgreSQL and exposes an HTTP API for managing file roots
2. **VersionerControlCenter** — A client subapp that connects to the sync server via HTTP to view and manage file roots
3. **VersionerClient** — A reusable HTTP client library with configurable retry support

This document describes the implementation decisions and architecture.

---

## 2. Architecture

```
┌─────────────────────────────────────────┐     ┌─────────────────────────────────────────┐
│         Machine A (Server)              │     │         Machine B (Client)              │
│                                         │     │                                         │
│  ┌───────────────────────────────────┐  │     │  ┌───────────────────────────────────┐  │
│  │   VersionerSyncServerSubapp       │  │     │  │  VersionerControlCenterSubapp     │  │
│  │   - Options: DB connection        │  │     │  │  - Options: server URL            │  │
│  │   - Frame: status + controls      │  │     │  │  - Frame: table + add/edit        │  │
│  └───────────────┬───────────────────┘  │     │  └───────────────┬───────────────────┘  │
│                  │                      │     │                  │                      │
│  ┌───────────────▼───────────────────┐  │     │  ┌───────────────▼───────────────────┐  │
│  │      VersionerSyncServer          │  │     │  │      VersionerClient              │  │
│  │   - PostgreSQL connection         │  │     │  │   - HTTP client with retry        │  │
│  │   - HTTP server (port 8090)       │◄─┼─────┼──│   - RetryPolicy configuration     │  │
│  │   - REST endpoints                │  │HTTP │  │   - ConnectionListener callbacks  │  │
│  └───────────────┬───────────────────┘  │     │  └───────────────────────────────────┘  │
│                  │                      │     │                                         │
│  ┌───────────────▼───────────────────┐  │     └─────────────────────────────────────────┘
│  │         PostgreSQL                │  │
│  │   - file_roots table              │  │
│  └───────────────────────────────────┘  │
│                                         │
└─────────────────────────────────────────┘
```

---

## 3. Package Structure

```
com.sodol.japp.versioner/
├── shared/
│   └── FileRoot.java                    # Shared entity (DS_Cfg for JSON)
└── client/
    ├── RetryPolicy.java                 # Retry configuration
    ├── ConnectionListener.java          # Status callback interface
    └── VersionerClient.java             # Reusable HTTP client

com.sodol.japp.subapps.versioner_sync_server/
├── VersionerSyncServer.java             # DB connection + HTTP server
├── VersionerSyncServerSubapp.java       # Subapp integration
└── VersionerSyncServerFrame.java        # Monitor frame

com.sodol.japp.subapps.versioner_control_center/
├── VersionerControlCenterSubapp.java    # Client subapp
├── VersionerControlCenterFrame.java     # Table + buttons frame
└── FileRootEditDialog.java              # Add/Edit modal dialog
```

**Design Decision:** The `versioner.shared` and `versioner.client` packages are NOT in `subapps/` because they are reusable libraries. Any subapp or background service can use `VersionerClient` without depending on the control center UI.

---

## 4. Design Decisions

### 4.1 JSON Serialization: DS_ORM

**Decision:** Use existing DS_ORM infrastructure for JSON serialization over HTTP.

**Rationale:**
- DS_ORM already exists and works well for configuration persistence
- `saveToNode()` converts POJO to Jackson ObjectNode
- `loadFromNode()` populates POJO from Jackson JsonNode
- No additional JSON framework needed

**Implementation:**
```java
// Entity class
public class FileRoot implements DS_Cfg {
    @DS_ORM protected int id;
    @DS_ORM protected String name;
    @DS_ORM protected String description;
    @DS_ORM protected String ignore;
    @DS_ORM protected String createdAt;
}

// Serialization for HTTP
String json = mapper.writeValueAsString(root.saveToNode());

// Deserialization from HTTP
JsonNode node = mapper.readTree(responseBody);
FileRoot root = new FileRoot();
root.loadFromNode(node, null);
```

### 4.2 Database Mapping: Manual

**Decision:** Manual POJO ↔ Database mapping instead of reflection-based ORM.

**Rationale:**
- Project philosophy: "no ORM magic", "readable code"
- Database schema is simple (one table for now)
- Explicit column mapping is easy to trace and debug
- No hidden SQL generation

**Implementation:**
```java
private FileRoot rowToFileRoot(ResultSet rs) throws SQLException {
    FileRoot root = new FileRoot();
    root.setId(rs.getInt("id"));
    root.setName(rs.getString("name"));
    root.setDescription(rs.getString("description"));
    root.setIgnore(rs.getString("ignore"));
    Timestamp ts = rs.getTimestamp("created_at");
    root.setCreatedAt(ts != null ? ts.toString() : null);
    return root;
}
```

### 4.3 HTTP Server: JDK Built-in

**Decision:** Use `com.sun.net.httpserver.HttpServer` (JDK built-in).

**Rationale:**
- Zero external dependencies
- Simple to set up for REST-like endpoints
- Sufficient for internal tool communication
- No servlet container overhead

**Implementation:**
```java
httpServer = HttpServer.create(new InetSocketAddress(8090), 0);
httpServer.createContext("/api/roots", this::handleRootsEndpoint);
httpServer.start();
```

### 4.4 HTTP Client: JDK Built-in

**Decision:** Use `java.net.http.HttpClient` (JDK 11+).

**Rationale:**
- Zero external dependencies
- Modern async-capable API
- Built-in timeout support
- Matches server choice (both JDK built-in)

### 4.5 Retry Strategy: Configurable Policy

**Decision:** Separate `RetryPolicy` class with factory methods for common patterns.

**Rationale:**
- Different use cases need different retry behavior:
  - UI apps: limited retries (don't hang forever)
  - Background sync: permanent retry (must eventually connect)
- Exponential backoff prevents server hammering
- Policy is separate from client logic (single responsibility)

**Factory Methods:**
```java
RetryPolicy.noRetry()      // Single attempt, fail immediately
RetryPolicy.limited(5)     // 5 attempts, 2s initial delay, 1.5x backoff
RetryPolicy.permanent()    // Infinite retries, 1s initial, 2x backoff, 30s max
```

### 4.6 Connection Callbacks: Listener Interface

**Decision:** Use `ConnectionListener` interface for status updates.

**Rationale:**
- Decouples client from UI
- UI can update widgets via `Display.asyncExec()`
- Background services can log or ignore
- Clean separation of concerns

**Interface:**
```java
public interface ConnectionListener {
    void onConnecting(int attempt, int maxAttempts);
    void onConnected();
    void onDisconnected(String reason);
    void onRetryScheduled(long delayMs);
}
```

---

## 5. HTTP API

| Method | Path | Request Body | Response | Description |
|--------|------|--------------|----------|-------------|
| GET | /api/roots | - | `[{FileRoot}, ...]` | List all file roots |
| POST | /api/roots | `{FileRoot}` (no id) | `{FileRoot}` (with id) | Create new root |
| PUT | /api/roots/{id} | `{FileRoot}` | `{FileRoot}` | Update existing root |

**FileRoot JSON:**
```json
{
    "id": 1,
    "name": "project_docs",
    "description": "Main documentation",
    "ignore": "*.tmp, .git/, node_modules/",
    "createdAt": "2026-01-22 10:30:00.0"
}
```

---

## 6. Database Schema

```sql
CREATE TABLE file_roots (
    id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    description TEXT,
    ignore TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_file_roots_name ON file_roots(name);
```

**Schema Creation:** The table is created automatically on first connection via `CREATE TABLE IF NOT EXISTS`. This is idempotent — safe to run every time.

---

## 7. Component Details

### 7.1 VersionerSyncServer

Combines PostgreSQL connection management and HTTP API server.

**Lifecycle:**
1. `connect()` — Connect to PostgreSQL, create schema if needed, start HTTP server
2. HTTP server handles requests on port 8090
3. `disconnect()` — Stop HTTP server, close database connection

**Key Methods:**
- `getAllRoots()` — Query database, return list of FileRoot
- `createRoot(FileRoot)` — INSERT, return with generated ID
- `updateRoot(FileRoot)` — UPDATE by ID

### 7.2 VersionerClient

Reusable HTTP client with configurable retry.

**Key Features:**
- Non-blocking `connect()` — retries happen on background thread
- Configurable retry policy
- Listener for status updates
- Thread-safe atomic state

**State Machine:**
```
DISCONNECTED → CONNECTING → CONNECTED
      ↑            │             │
      └────────────┴─────────────┘
           (on error or disconnect)
```

### 7.3 VersionerControlCenterFrame

UI for managing file roots.

**Layout:**
```
┌─────────────────────────────────────────────────────┐
│  Status: Connecting... (2/5)    [Connect] [Disconn] │
├─────────────────────────────────────────────────────┤
│  ┌─────────────────────────────────────────────┐    │
│  │ ID │ Name        │ Description    │ Ignore  │    │
│  ├────┼─────────────┼────────────────┼─────────┤    │
│  │ 1  │ project_docs│ Main docs      │ *.tmp   │    │
│  └─────────────────────────────────────────────┘    │
│                                                     │
│  [Add Root...]  [Edit Root...]                      │
│                                                     │
│  Error: Connection failed after 5 attempts          │
└─────────────────────────────────────────────────────┘
```

**Status Colors:**
- Green: Connected
- Orange: Connecting / Retrying
- Red: Disconnected / Error

---

## 8. Usage Examples

### Server Side (VersionerSyncServerSubapp)

Configured via Options dialog:
- Host: 192.168.1.55
- Port: 5432
- Database: versioner
- Username: versioner
- Password: versioner
- Auto-connect: checkbox

### Client Side — UI App

```java
VersionerClient client = new VersionerClient(
    "http://192.168.1.55:8090",
    RetryPolicy.limited(5)
);

client.setConnectionListener(new ConnectionListener() {
    @Override
    public void onConnecting(int attempt, int max) {
        Display.getDefault().asyncExec(() -> {
            statusLabel.setText("Connecting... (" + attempt + "/" + max + ")");
        });
    }
    
    @Override
    public void onConnected() {
        Display.getDefault().asyncExec(() -> {
            statusLabel.setText("Connected");
            refreshTable();
        });
    }
    
    // ... other callbacks
});

client.connect();
```

### Client Side — Background Service

```java
VersionerClient client = new VersionerClient(
    "http://192.168.1.55:8090",
    RetryPolicy.permanent()
);

client.connect();  // Will retry forever until connected

// Later, when connected:
List<FileRoot> roots = client.getRoots();
client.createRoot(new FileRoot("backup", "Backup files", "*.tmp"));
```

---

## 9. Future Extensions

Based on `docs/versioner_phase01.md`, future phases will add:

- File uploads and storage (`file_entries` table)
- Version history
- File scanning and change detection
- Real-time notifications
- Batch comparison API

The current architecture supports these extensions:
- `VersionerClient` can add new HTTP methods
- `FileRoot` pattern can be replicated for `FileEntry`
- Retry logic works for any HTTP operation
