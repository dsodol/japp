# Versioner Implementation Documentation

## 1. Overview

Versioner is a file synchronization system consisting of:

1. **VersionerSyncServer** — A subapp that connects to PostgreSQL and exposes an HTTP API for managing file roots and file entries
2. **VersionerControlCenter** — A client subapp that connects to the sync server via HTTP to view and manage file roots (admin UI)
3. **VersionerSyncClient** — A client subapp that maps server roots to local directories and uploads files
4. **VersionerClient** — A reusable HTTP client library with configurable retry and long-poll change notifications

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
│  ┌───────────────▼───────────────────┐  │     │  ┌───────────────────────────────────┐  │
│  │         PostgreSQL                │  │     │  │  VersionerSyncClientSubapp        │  │
│  │   - file_roots table              │  │     │  │  - Options: server URL, mappings  │  │
│  │   - file_entries table            │  │     │  │  - Frame: roots table + upload    │  │
│  └───────────────────────────────────┘  │     │  └───────────────┬───────────────────┘  │
│                                         │     │                  │                      │
└─────────────────────────────────────────┘     │  ┌───────────────▼───────────────────┐  │
                                                │  │      VersionerSyncClient          │  │
                                                │  │   - Wraps VersionerClient         │  │
                                                │  │   - Permanent retry policy        │  │
                                                │  │   - Root→local path mappings      │  │
                                                │  │   - File upload with SHA-256      │  │
                                                │  └───────────────────────────────────┘  │
                                                │                                         │
                                                └─────────────────────────────────────────┘
```

---

## 3. Package Structure

```
com.sodol.japp.versioner/
├── shared/
│   ├── FileRoot.java                    # Shared entity for file roots
│   ├── FileEntry.java                   # Shared entity for file entries (legacy)
│   ├── DirEntry.java                    # Directory hierarchy entity
│   ├── FileInfo.java                    # File metadata entity
│   ├── FileVersion.java                 # Version history entity
│   ├── TreeResponse.java                # Response for tree endpoint
│   ├── FileUploadResult.java            # Response for file upload (file + version)
│   └── ChangeType.java                  # Enum for change notification types
├── client/
│   ├── RetryPolicy.java                 # Retry configuration
│   ├── ConnectionListener.java          # Connection status callback interface
│   ├── ChangeListener.java              # Change notification callback interface
│   └── VersionerClient.java             # Reusable HTTP client with long-poll
├── sync_client/
│   ├── VersionerSyncClient.java         # Wraps VersionerClient with permanent retry
│   └── SyncClientListener.java          # Listener for sync client events
└── tests/
    ├── VersionerTest_01.java            # Basic CRUD test
    └── VersionerTest_02.java            # Long-poll notification test

com.sodol.japp.subapps.versioner_sync_server/
├── VersionerSyncServer.java             # DB connection + HTTP server + long-poll
├── VersionerSyncServerSubapp.java       # Subapp integration
└── VersionerSyncServerFrame.java        # Monitor frame (title: "Versioner Sync Server")

com.sodol.japp.subapps.versioner_control_center/
├── VersionerControlCenterSubapp.java    # Admin client subapp
├── VersionerControlCenterFrame.java     # Tree-based DB explorer with detail panel
├── FileRootEditDialog.java              # Add/Edit root modal dialog
└── InputDialog.java                     # Simple text input dialog

com.sodol.japp.subapps.versioner_sync_client/
├── VersionerSyncClientSubapp.java       # Sync client subapp
├── VersionerSyncClientFrame.java        # Roots table with local path mappings
└── RootMappingCfg.java                  # Persisted root→local path mapping
```

**Design Decision:** The `versioner.shared`, `versioner.client`, and `versioner.sync_client` packages are NOT in `subapps/` because they are reusable libraries. Any subapp or background service can use them without depending on UI.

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

### 5.1 File Roots Endpoints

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

### 5.2 File Entries Endpoints

| Method | Path | Request Body | Response | Description |
|--------|------|--------------|----------|-------------|
| POST | /api/entries | `{FileEntry}` | `{FileEntry}` (with id) | Upload file entry |

**FileEntry JSON:**
```json
{
    "id": 123,
    "fileRootId": 1,
    "relativePath": "docs/readme.txt",
    "content": "SGVsbG8gV29ybGQh...",
    "contentHash": "a591a6d40bf420404a011733cfb7b190d62c65bf0bcda32b57b277d9ad9f146e",
    "sizeBytes": 12,
    "fileCreatedAt": "2026-01-22 10:00:00",
    "fileModifiedAt": "2026-01-22 10:30:00",
    "clientIp": "192.168.1.100",
    "machineName": "WORKSTATION-1",
    "clientReadAt": "2026-01-22 14:55:00",
    "serverReceivedAt": "2026-01-22 14:55:01"
}
```

**Notes:**
- `content` is Base64-encoded file bytes
- `contentHash` is SHA-256 hex string (64 characters)
- `clientIp` is set by server from request, not from client-provided data
- `serverReceivedAt` is set by server on insert

### 5.3 Long-Poll Endpoint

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

### 5.4 Tree and Version Endpoints (New Schema)

| Method | Path | Query Params | Response | Description |
|--------|------|--------------|----------|-------------|
| GET | /api/roots/{id}/tree | includeDeleted | `{dirs, files}` | Get full tree for a root |
| POST | /api/dirs | - | `DirEntry` | Create directory |
| PUT | /api/dirs/{id} | - | `DirEntry` | Rename directory |
| DELETE | /api/dirs/{id} | - | 204 | Soft-delete directory and contents |
| POST | /api/dirs/{id}/files | - | `FileUploadResult` | Upload file to directory |
| GET | /api/files/{id}/versions | - | `[FileVersion, ...]` | Get version history |
| DELETE | /api/files/{id} | - | 204 | Soft-delete file |
| GET | /api/versions/{id}/content | - | Binary | Download version content |
| DELETE | /api/roots/{id} | - | 204 | Soft-delete root and contents |

### 5.5 Directory and File Operations

**POST /api/dirs — Create Directory**

Request:
```json
{"rootId": 1, "parentId": 5, "name": "new_folder"}
```
Note: `parentId` is null for root-level directories.

Response (201 Created):
```json
{"dirId": 10, "rootId": 1, "parentId": 5, "name": "new_folder", "isDeleted": false, "createdAt": "..."}
```

**PUT /api/dirs/{id} — Rename Directory**

Request:
```json
{"name": "renamed_folder"}
```

Response (200 OK): Updated `DirEntry`

**POST /api/dirs/{dirId}/files — Upload File**

Creates file record if needed, always creates new version. Auto-links version history.

Request:
```json
{
    "name": "document.txt",
    "content": "SGVsbG8gV29ybGQh...",
    "contentHash": "a591a6d40bf420404a...",
    "sizeBytes": 12,
    "machineName": "WORKSTATION-1",
    "fileModifiedAt": "2026-01-22 10:30:00"
}
```

Response (201 Created):
```json
{
    "file": {"fileId": 1, "dirId": 5, "name": "document.txt", "lastVersionId": 1, ...},
    "version": {"versionId": 1, "fileId": 1, "sizeBytes": 12, ...}
}
```

**Upload Logic:**
1. Check if file with same name exists in directory (not deleted)
2. If exists: use existing fileId, get lastVersionId for linking
3. If not exists: INSERT into files table
4. INSERT into versions table with prevVersionId = lastVersionId
5. UPDATE files.lastVersionId to new versionId
6. Return both file and version info

**TreeResponse JSON:**
```json
{
    "dirs": [
        {"dirId": 1, "rootId": 1, "parentId": null, "name": "docs", "isDeleted": false, "createdAt": "..."},
        {"dirId": 2, "rootId": 1, "parentId": 1, "name": "images", "isDeleted": false, "createdAt": "..."}
    ],
    "files": [
        {"fileId": 1, "dirId": 1, "name": "readme.txt", "lastVersionId": 3, "isDeleted": false, "createdAt": "..."}
    ]
}
```

**FileVersion JSON (in list, no content):**
```json
{
    "versionId": 3,
    "fileId": 1,
    "prevVersionId": 2,
    "contentHash": "a591a6d40bf420404a011733cfb7b190d62c65bf0bcda32b57b277d9ad9f146e",
    "sizeBytes": 1234,
    "fileModifiedAt": "2026-01-22 10:30:00",
    "clientIp": "192.168.1.100",
    "machineName": "WORKSTATION-1",
    "serverReceivedAt": "2026-01-22 14:55:01"
}
```

---

## 6. Database Schema

### 6.1 file_roots Table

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

### 6.2 file_entries Table

```sql
CREATE TABLE file_entries (
    id BIGSERIAL PRIMARY KEY,
    file_root_id INT NOT NULL REFERENCES file_roots(id),
    relative_path VARCHAR(500) NOT NULL,
    content BYTEA NOT NULL,
    content_hash CHAR(64) NOT NULL,
    size_bytes BIGINT NOT NULL,
    file_created_at TIMESTAMP,
    file_modified_at TIMESTAMP,
    client_ip INET,
    machine_name VARCHAR(255),
    client_read_at TIMESTAMP,
    server_received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_file_entries_root_path ON file_entries(file_root_id, relative_path);
```

**Column Notes:**
- `content` — File bytes stored as PostgreSQL BYTEA (decoded from Base64 on insert)
- `content_hash` — SHA-256 hex string for deduplication and integrity checking
- `relative_path` — Path within root using forward slashes (e.g., "docs/readme.txt")
- `client_ip` — Captured from HTTP request, not client-provided
- `server_received_at` — Auto-set on insert via DEFAULT

### 6.3 New Schema: dirs, files, versions

The new schema provides hierarchical directory structure and version history.

**dirs Table:**
```sql
CREATE TABLE dirs (
    dir_id SERIAL PRIMARY KEY,
    root_id INT NOT NULL,
    parent_id INT,                    -- NULL = root-level directory
    name VARCHAR(255) NOT NULL,
    is_deleted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_dirs_root ON dirs(root_id);
CREATE INDEX idx_dirs_parent ON dirs(parent_id);
```

**files Table:**
```sql
CREATE TABLE files (
    file_id SERIAL PRIMARY KEY,
    dir_id INT NOT NULL,
    name VARCHAR(255) NOT NULL,
    last_version_id BIGINT,           -- Pointer to head of version chain
    is_deleted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_files_dir ON files(dir_id);
```

**versions Table:**
```sql
CREATE TABLE versions (
    version_id BIGSERIAL PRIMARY KEY,
    file_id INT NOT NULL,
    prev_version_id BIGINT,           -- Linked list for version history
    content BYTEA NOT NULL,
    content_hash CHAR(64) NOT NULL,
    size_bytes BIGINT NOT NULL,
    file_modified_at TIMESTAMP,
    client_ip INET,
    machine_name VARCHAR(255),
    server_received_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_versions_file ON versions(file_id);
```

**Design Notes:**
- `is_deleted` — Soft delete flag, allows recovery
- `last_version_id` — Points to newest version (head of linked list)
- `prev_version_id` — Links versions in reverse chronological order
- No foreign key constraints — integrity maintained in application code

**Schema Creation:** Tables are created automatically on first connection via `CREATE TABLE IF NOT EXISTS`. This is idempotent — safe to run every time.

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

### 7.3 VersionerSyncClient

Wraps VersionerClient with permanent retry policy for sync agent use.

**Key Characteristics:**
- **Permanent connection** — Uses `RetryPolicy.permanent()`, never gives up
- **Long-poll subscription** — Subscribes to `ChangeType.ROOTS` automatically
- **Cached roots** — Maintains `List<FileRoot>` refreshed on connect and change notifications
- **Error logging** — Logs connection failures at ERROR level for visibility
- **File upload** — Reads file, computes SHA-256 hash, uploads to server

**Public API:**
```java
public class VersionerSyncClient {
    public void connect()                    // Permanent retry, non-blocking
    public void disconnect()
    public boolean isConnected()
    public boolean isConnecting()
    public List<FileRoot> getCachedRoots()
    public FileRoot getRootById(int id)
    public FileEntry uploadFile(int rootId, Path filePath, Path rootLocalPath)
    public void setListener(SyncClientListener listener)
}
```

**SyncClientListener Interface:**
```java
public interface SyncClientListener {
    void onConnecting(int attempt);      // Called on each retry
    void onConnected();                  // Connection established
    void onDisconnected(String reason);  // Connection lost
    void onRetryScheduled(long delayMs); // Retry scheduled
    void onRootsChanged();               // Roots refreshed from server
}
```

**File Upload Flow:**
```java
public FileEntry uploadFile(int rootId, Path filePath, Path rootLocalPath) {
    byte[] content = Files.readAllBytes(filePath);
    String hash = computeSha256(content);
    String relativePath = rootLocalPath.relativize(filePath).toString().replace('\\', '/');

    FileEntry entry = new FileEntry();
    entry.setFileRootId(rootId);
    entry.setRelativePath(relativePath);
    entry.setContent(Base64.getEncoder().encodeToString(content));
    entry.setContentHash(hash);
    entry.setSizeBytes(content.length);
    entry.setMachineName(System.getenv("COMPUTERNAME"));
    // ... timestamps

    return client.uploadEntry(entry);
}
```

### 7.4 VersionerSyncClientFrame

UI for the sync client — shows roots table with local path mappings.

**Layout:**
```
┌─────────────────────────────────────────────────────────────┐
│  Status: Connected                    [Connect] [Disconnect] │
├─────────────────────────────────────────────────────────────┤
│  ┌─────────────────────────────────────────────────────┐    │
│  │ Root Name │ Description │ Ignore │ Local Path       │    │
│  ├───────────┼─────────────┼────────┼──────────────────┤    │
│  │ docs      │ Documents   │ *.tmp  │ C:\sync\docs     │    │
│  │ backup    │ Backups     │        │ (not mapped)     │    │
│  └─────────────────────────────────────────────────────┘    │
├─────────────────────────────────────────────────────────────┤
│  (Reserved area for future sync status/log)                 │
└─────────────────────────────────────────────────────────────┘
```

**Root Mappings Configuration:**
- Stored in subapp: `Map<Integer, RootMappingCfg> rootMappings`
- Key: root ID (stable, database-assigned)
- Value: `RootMappingCfg` containing `Path localPath`
- Configured in Options dialog (double-click to browse)

**Note:** Manual file upload was removed. Future automatic sync will use these mappings.

### 7.5 VersionerControlCenterFrame

Tree-based DB explorer for managing file roots, directories, files, and version history.

**Layout:**
```
┌─────────────────────────────────────────────────────────────────────────┐
│  Status: Connected                           [Connect] [Disconnect]     │
├─────────────────────────────────────────────────────────────────────────┤
│  [ ] Show deleted                                                       │
├────────────────────────────┬────────────────────────────────────────────┤
│                            │                                            │
│  ▼ project_docs            │  ┌─ Root Properties ─────────────────────┐ │
│    ▼ docs/                 │  │ Name: project_docs                    │ │
│        readme.txt          │  │ Description: Main documentation       │ │
│        guide.md            │  │ Ignore: *.tmp, .git/                  │ │
│    ▼ src/                  │  │ Created: 2026-01-22 10:30             │ │
│        main.java           │  │                                       │ │
│  ▼ backup_files            │  │ [Edit Root...] [Delete Root...]       │ │
│    ▼ archive/              │  └───────────────────────────────────────┘ │
│        old.zip             │                                            │
│                            │                                            │
├────────────────────────────┴────────────────────────────────────────────┤
│  [Add Root...]                                          Error label     │
└─────────────────────────────────────────────────────────────────────────┘
```

**Context-Sensitive Detail Panel:**
- **Root selected:** Shows properties (name, description, ignore, created_at) + Edit/Add Directory/Delete buttons
- **Directory selected:** Shows path, created_at + Add Subdirectory/Rename/Upload File/Delete buttons
- **File selected:** Shows version history table + Download/Delete buttons

**Version History Table (when file selected):**
| # | Modified | Size | Machine |
|---|----------|------|---------|
| 3 | 2026-01-22 14:30 | 1.1KB | WORK-1 |
| 2 | 2026-01-21 09:15 | 1.0KB | WORK-1 |
| 1 | 2026-01-20 16:00 | 0.9KB | WORK-1 |

**Show Deleted Checkbox:**
- When checked: re-fetches tree with `?includeDeleted=true`
- Deleted items shown in gray

**Status Colors:**
- Green: Connected
- Orange: Connecting / Retrying
- Red: Disconnected / Error
- Gray: Deleted items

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

## 10. Implementation Status

### Completed

| Feature | Status |
|---------|--------|
| file_roots table + CRUD API | ✓ |
| file_entries table + upload API (legacy) | ✓ |
| New schema: dirs, files, versions tables | ✓ |
| Long-poll change notifications | ✓ |
| VersionerControlCenter (tree-based DB explorer) | ✓ |
| VersionerSyncClient (sync agent) | ✓ |
| Root→local path mappings | ✓ |
| Tree endpoint (/api/roots/{id}/tree) | ✓ |
| Version history endpoint (/api/files/{id}/versions) | ✓ |
| Version download (/api/versions/{id}/content) | ✓ |
| Soft delete (roots, dirs, files) | ✓ |
| Show/hide deleted items toggle | ✓ |
| Create directory (POST /api/dirs) | ✓ |
| Rename directory (PUT /api/dirs/{id}) | ✓ |
| Upload file (POST /api/dirs/{id}/files) | ✓ |
| Control Center: Add Directory button | ✓ |
| Control Center: Rename Directory button | ✓ |
| Control Center: Upload File button | ✓ |

### Future Work

Based on `docs/versioner-requirements.md`, future phases will add:

- **Automatic upload** — File watcher or polling-based change detection
- **Reconnect synchronization** — Compare local state with server on reconnect
- **Real-time notifications** — File change broadcasts to other clients
- **Batch comparison API** — Compare local files with server history
- **Version comparison** — Compare two versions of a file

The current architecture supports these extensions:
- `ChangeType` enum can add new values (FILES, VERSIONS)
- `VersionerClient` helpers work with any `DS_Cfg` entity
- Long-poll infrastructure handles multiple change types
- Retry logic works for any HTTP operation
- `versions` table with linked list supports full version history
