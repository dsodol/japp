# Versioner Implementation Documentation

## 1. Overview

Versioner is a file synchronization system consisting of:

1. **VersionerSyncServer** — A subapp that connects to PostgreSQL and exposes an HTTP API for managing file roots
2. **VersionerControlCenter** — A client subapp that connects to the sync server via HTTP to view and manage file roots
3. **VersionerClient** — A reusable HTTP client library with configurable retry and long-poll change notifications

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
│  │   - HTTP server (port 8090)       │◄─┼─────┼──│   - Long-poll change notifications│  │
│  │   - REST endpoints                │  │HTTP │  │   - POJO-in, POJO-out API         │  │
│  │   - Long-poll /api/changes        │  │     │  │   - ConnectionListener callbacks  │  │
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
│   ├── FileRoot.java                    # Shared entity (DS_Cfg for JSON)
│   └── ChangeType.java                  # Enum for change notification types
├── client/
│   ├── RetryPolicy.java                 # Retry configuration
│   ├── ConnectionListener.java          # Connection status callback interface
│   ├── ChangeListener.java              # Change notification callback interface
│   └── VersionerClient.java             # Reusable HTTP client with long-poll
└── tests/
    ├── VersionerTest_01.java            # Basic CRUD test
    └── VersionerTest_02.java            # Long-poll notification test

com.sodol.japp.subapps.versioner_sync_server/
├── VersionerSyncServer.java             # DB connection + HTTP server + long-poll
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
httpServer.createContext("/api/changes", this::handleChangesEndpoint);
httpServer.start();
```

### 4.4 HTTP Client: JDK Built-in with POJO Abstraction

**Decision:** Use `java.net.http.HttpClient` (JDK 11+) with layered abstraction.

**Rationale:**
- Zero external dependencies
- Modern async-capable API
- Built-in timeout support
- Three-layer abstraction hides HTTP details from business logic

**HTTP Abstraction Layers:**
```
Public API:     createRoot(FileRoot) → FileRoot
                    ↓
POJO helpers:   post(path, body, type) → T
                    ↓
HTTP helper:    request(method, path, body, status) → String
```

**Implementation:**
```java
// Public API - clean POJO-in, POJO-out
public FileRoot createRoot(FileRoot root) throws IOException {
    return post("/api/roots", root, FileRoot.class);
}

public List<FileRoot> getRoots() throws IOException {
    return getList("/api/roots", FileRoot.class);
}

// POJO-level helpers (private)
private <T extends DS_Cfg> T post(String path, DS_Cfg body, Class<T> responseType) throws IOException {
    checkConnected();
    String response = request("POST", path, serialize(body), 201);
    T result = deserialize(response, responseType);
    log.debug("POST {} -> {}", path, result);
    return result;
}

// Low-level HTTP helper (private)
private String request(String method, String path, String body, int expectedStatus) throws IOException {
    // Build HttpRequest, send, check status, return body
}
```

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

### 4.7 Change Types: Enum

**Decision:** Use `ChangeType` enum instead of string constants.

**Rationale:**
- Type-safe, IDE auto-complete
- No risk of typos
- Easy to add new types in future
- Wire format conversion via `value()` and `fromValue()`

**Implementation:**
```java
public enum ChangeType {
    ROOTS;

    public String value() { return name().toLowerCase(); }
    public static ChangeType fromValue(String v) { return valueOf(v.toUpperCase()); }
}
```

### 4.8 Change Notifications: Long-Poll

**Decision:** Use HTTP long-polling for real-time change notifications.

**Rationale:**
- Works through firewalls and proxies (unlike WebSockets)
- Simple to implement with JDK HttpServer
- Client controls polling rate via retry policy
- No persistent connections to manage

**How it works:**
1. Client sends `GET /api/changes?since=<version>&types=roots`
2. Server holds request until change occurs OR 30s timeout
3. Server returns `{"version": N, "changed": ["roots"]}`
4. Client immediately re-polls with new version

---

## 5. HTTP API

### 5.1 CRUD Endpoints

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

### 5.2 Long-Poll Endpoint

| Method | Path | Query Params | Response | Description |
|--------|------|--------------|----------|-------------|
| GET | /api/changes | since, types | `{version, changed}` | Wait for changes |

**Query Parameters:**
- `since` — Client's last known version (default: 0)
- `types` — Comma-separated change types to watch (e.g., `roots,files`)

**Response:**
```json
{
    "version": 8,
    "changed": ["roots"]
}
```

**Behavior:**
- If `version > since`: Returns immediately with changed types
- If `version == since`: Holds request up to 30 seconds
- On timeout: Returns current version with empty `changed` array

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

Combines PostgreSQL connection management, HTTP API server, and long-poll notifications.

**Lifecycle:**
1. `connect()` — Connect to PostgreSQL, create schema if needed, start HTTP server
2. HTTP server handles requests on port 8090
3. `disconnect()` — Stop HTTP server, cancel waiting polls, close database connection

**Key Fields for Long-Poll:**
```java
private final AtomicLong changeVersion = new AtomicLong(0);
private final List<PendingPoll> waitingPolls = new CopyOnWriteArrayList<>();
private ScheduledExecutorService pollTimeoutExecutor;

private record PendingPoll(HttpExchange exchange, long sinceVersion,
                           Set<ChangeType> types, ScheduledFuture<?> timeout) {}
```

**Change Notification Flow:**
```java
// Called from createRoot(), updateRoot()
private void notifyChange(ChangeType type) {
    changeVersion.incrementAndGet();
    wakeWaitingPolls(type);
}

private void wakeWaitingPolls(ChangeType changedType) {
    List<PendingPoll> toWake = new ArrayList<>();
    for (PendingPoll poll : waitingPolls) {
        if (poll.types.isEmpty() || poll.types.contains(changedType)) {
            toWake.add(poll);
        }
    }
    for (PendingPoll poll : toWake) {
        waitingPolls.remove(poll);
        poll.timeout.cancel(false);
        sendChangesResponse(poll.exchange, changeVersion.get(), Set.of(changedType));
    }
}
```

### 7.2 VersionerClient

Reusable HTTP client with configurable retry and long-poll change notifications.

**Key Features:**
- Non-blocking `connect()` — retries happen on background thread
- Configurable retry policy
- Listener for connection status updates
- Long-poll listener for change notifications
- Thread-safe atomic state
- POJO-in, POJO-out public API

**Change Notification API:**
```java
// Subscribe to change types (before connect)
client.subscribe(ChangeType.ROOTS);

// Set listener (before connect)
client.setChangeListener(types -> {
    System.out.println("Changed: " + types);
    refreshUI();
});

client.connect();  // Starts polling after connection
```

**Poll Loop:**
```java
private void pollLoop() {
    while (connected.get() && !stopRequested.get()) {
        try {
            String path = "/api/changes?since=" + knownVersion + "&types=" + types;
            String response = requestWithTimeout("GET", path, null, 200, 35_000);

            // Parse response, update knownVersion, notify listener if changed

        } catch (IOException e) {
            // Use retryPolicy for reconnection attempts
        }
    }
}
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

### Client Side — UI App with Change Notifications

```java
VersionerClient client = new VersionerClient(
    "http://192.168.1.55:8090",
    RetryPolicy.limited(5)
);

// Subscribe to changes before connecting
client.subscribe(ChangeType.ROOTS);
client.setChangeListener(types -> {
    Display.getDefault().asyncExec(() -> {
        refreshTable();  // Reload data when server changes
    });
});

client.setConnectionListener(new ConnectionListener() {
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

client.subscribe(ChangeType.ROOTS);
client.setChangeListener(types -> {
    log.info("Server data changed: {}", types);
    syncLocalCache();
});

client.connect();  // Will retry forever until connected
```

---

## 9. Tests

### 9.1 VersionerTest_01 — Basic CRUD

Location: `com.sodol.japp.versioner.tests.VersionerTest_01`

Tests:
1. Drop and create test database
2. Start VersionerSyncServer
3. Connect VersionerClient
4. Create two file roots
5. List all roots
6. Verify counts and IDs

Run:
```
mcp runJavaUtilityClassWithoutCompilation
source_file: src/main/java/com/sodol/japp/versioner/tests/VersionerTest_01.java
```

### 9.2 VersionerTest_02 — Long-Poll Notifications

Location: `com.sodol.japp.versioner.tests.VersionerTest_02`

Tests:
1. Drop and create test database
2. Start VersionerSyncServer
3. Connect Client A (no subscriptions)
4. Connect Client B (subscribed to ROOTS)
5. Client A creates a root
6. Verify Client B receives change notification
7. Client B fetches updated list

Run:
```
mcp runJavaUtilityClassWithoutCompilation
source_file: src/main/java/com/sodol/japp/versioner/tests/VersionerTest_02.java
```

---

## 10. Future Extensions

Based on `docs/versioner_phase01.md`, future phases will add:

- File uploads and storage (`file_entries` table)
- Version history
- File scanning and change detection
- Batch comparison API
- Additional change types (FILES, VERSIONS)

The current architecture supports these extensions:
- `ChangeType` enum can add new values
- `VersionerClient` helpers work with any `DS_Cfg` entity
- Long-poll infrastructure handles multiple change types
- Retry logic works for any HTTP operation
