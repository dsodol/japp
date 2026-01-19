# Versioner: Requirements Specification

## 1. Purpose

Personal file synchronization and versioning system. Single user, multiple Windows machines, central server. Automatic upload, manual download, complete version history.

## 2. Functional Requirements

### 2.1 File Synchronization

1. Server has a set of configurable "file sync roots"
2. Each root can be configured with comma-separated file masks for inclusion (empty = include all)
3. Each root can be configured with comma-separated file AND directory masks for exclusion (empty = exclude none)
4. Client maps server's roots (all or some) to local directories
5. Client periodically searches all subdirs of the root satisfying inclusion mask and excludes dirs by the exclusion masks
6. In the resulting subdirs, the client looks for files satisfying the inclusion mask and filters them out by exclusion masks
7. E.g. if inclusion mask is *.txt and exclusion mask contains dir01/1.txt, dir01/1.txt will not be synced
8. Client detects local file changes and uploads to server automatically
9. Detection occurs within seconds of modification
10. Server stores every uploaded version indefinitely
11. User manually pulls updates from server to local machine
12. Before overwriting local file, current version is uploaded as backup

### 2.2 Version History

1. Every version is preserved, never deleted or overwritten
2. User can browse complete history for any file
3. User can retrieve any previous version

### 2.3 Provenance Tracking

Each stored version records:

1. Client IP address
2. Machine name
3. Timestamp when client read the file

### 2.4 Update Notifications

1. Clients receive notification when newer versions exist on server
2. Notifications are near real-time when connection allows

### 2.5 Virtual File Namespace

1. Server stores paths as virtual: `/file_root01/dir/file.txt`
2. Server has no knowledge of client filesystem structure
3. File roots are configured on both server and client
4. Server defines which virtual roots exist
5. Client maps virtual roots to local directories

### 2.6 File Filtering

1. Include masks specify which files to sync (by pattern)
2. Exclude masks specify which files to skip (by pattern)
3. Directory exclusions skip entire subtrees

## 3. Non-Functional Requirements

### 3.1 Safety

1. No data loss under any circumstance
2. Local files never overwritten without server backup first

### 3.2 Non-Intrusive Operation

1. File reading never blocks user writes
2. Background operation with minimal resource usage

### 3.3 Transparency

1. User always knows current sync status
2. Clear indication of pending uploads and available updates

### 3.4 Scale

1. Hundreds to low thousands of files
2. Files measured in kilobytes (text-focused)
3. Single user
4. 2-10 client machines

### 3.5 Platform

1. Windows only (server and clients)

## 4. Technical Requirements

### 4.1 Change Detection

1. Polling-based file scanning
2. No filesystem watch APIs

### 4.2 File Access

1. Open files with shared read mode
2. Must allow concurrent writes by other processes

### 4.3 Storage

1. PostgreSQL database backend

## 5. Database Structure

### 5.1 Table: `file_roots`

| Column | Type | Purpose |
|--------|------|---------|
| id | serial | PK (autoincrement, immutable) |
| name | varchar(50) | Logical name: `project_docs` |
| description | text | Human-readable |
| include_patterns | text | Comma-separated globs: `*.txt,*.md` |
| exclude_patterns | text | Comma-separated globs: `*.tmp,~$*` |
| exclude_dirs | text | Comma-separated: `.git,node_modules` |
| created_at | timestamp | When created |

### 5.2 Table: `file_entries`

| Column | Type | Purpose |
|--------|------|---------|
| id | bigserial | PK |
| file_root_id | int | FK → file_roots.id |
| relative_path | varchar(500) | Path within root |
| content | bytea | File bytes |
| content_hash | char(64) | SHA-256 |
| size_bytes | bigint | Size |
| file_created_at | timestamp | Client filesystem: creation time |
| file_modified_at | timestamp | Client filesystem: last modified |
| client_ip | inet | Uploader IP |
| machine_name | varchar(255) | COMPUTERNAME |
| client_read_at | timestamp | When client read for upload |
| server_received_at | timestamp | When server stored it |

## 6. File Scanning

### 6.1 Polling Strategy

The client scans configured directories every 5 seconds. This interval balances responsiveness with resource usage. Polling is chosen over filesystem watch APIs for simplicity and reliability - no missed events, no buffer overflows, deterministic behavior.

### 6.2 Change Detection

For each file encountered during scan, the client compares current metadata against the previous scan state:

1. File not seen before → compare against server history (see section 10), then decide
2. Modified time changed → modified file, queue for upload
3. Size changed → modified file, queue for upload
4. Metadata unchanged → skip

Hash computation is expensive. Hashes are computed only after metadata indicates a change, not during scanning.

### 6.3 Scan Optimization

Windows updates a directory's modified time when its contents change. The scanner can skip recursing into directories whose modified time hasn't changed since last scan. This optimization significantly reduces scan time for large trees with localized changes.

### 6.4 Stability Detection

Before reading a file for upload, the client verifies the file is not actively being written:

1. Record file's modified time and size
2. Wait 200ms
3. Check modified time and size again
4. If unchanged → file is stable, proceed to read
5. If changed → repeat from step 1
6. Maximum 10 attempts (2 seconds total)
7. If still unstable after 2 seconds → skip this file, retry next scan cycle

This catches files being written incrementally and avoids uploading partial content.

## 7. File Reading

### 7.1 The Windows Locking Problem

Windows file locking is aggressive. Applications typically open files with exclusive or limited sharing modes. If the versioner client opens a file with an incompatible mode, it either blocks waiting for the lock or fails with a sharing violation. Worse, if the client holds an incompatible lock, it can prevent the user from saving their work.

The requirement is absolute: the client must never interfere with user writes under any circumstances.

### 7.2 Share Mode Solution

Windows `CreateFile` API accepts a share mode parameter that specifies what operations other processes may perform while the file is open. The client must open files with maximum sharing:

```
FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE
```

This combination allows other processes to read, write, and delete the file while the client is reading. The client tolerates any concurrent modification.

### 7.3 FFM Implementation

Standard Java file APIs do not expose Windows share modes. The client uses Java 21's Foreign Function & Memory API to call Windows `CreateFileW` directly:

```java
interface FileReader {
    byte[] readFully(Path path) throws IOException;
}

class WindowsSharedFileReader implements FileReader {
    // Uses FFM to call CreateFileW with:
    // - GENERIC_READ access
    // - FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE
    // Returns file contents as byte array
}
```

The scanner depends on the `FileReader` interface, not the Windows-specific implementation. This isolates platform-specific code and allows testing with mock implementations.

### 7.4 Read Strategy

1. Open file with shared read mode via FFM
2. Read entire file into memory (files are small - kilobytes)
3. Close file immediately to minimize lock duration
4. Compute SHA-256 hash from memory buffer
5. Proceed with upload

### 7.5 Error Handling

On `ERROR_SHARING_VIOLATION` or `ERROR_ACCESS_DENIED`:

1. Log the error with file path
2. Skip this file for current cycle
3. File remains in queue, retried on next scan (5 seconds)
4. No blocking, no waiting for lock release

On read failure mid-stream (file deleted or modified during read):

1. Discard partial data
2. Log error
3. Retry next cycle

### 7.6 Concurrent Modification Risk

If the client reads while another process writes, the read may capture partial or mixed content. This is acceptable because:

1. Stability detection catches most active writes
2. Most editors use atomic write (temp file + rename)
3. If corrupt content is captured, it becomes a version
4. Next scan detects the completed write and uploads correct version
5. No data is ever lost - just an extra version in history

## 8. Architecture Principles

### 8.1 Server Role: Dumb Storage

The server's role is deliberately simple: store everything it receives, return what is asked. The server makes no decisions about what to store or skip. This design ensures reliability and prevents data loss.

When the server receives an upload request, it stores the version unconditionally. The server does not check if the content already exists, does not deduplicate, and does not refuse storage based on any criteria. Every upload creates a new version entry in the database.

This principle exists because the server cannot safely make storage decisions. If the server were to skip an upload because it determined the content was "duplicate," it would be making an assumption that could be wrong. Hash collisions, transmission errors, or client bugs could cause the server to incorrectly skip a genuine new version. By always storing, the server guarantees that no upload is ever lost.

The worst-case outcome of this design is extra versions in storage — multiple copies of identical content. This is acceptable. The alternative — missing versions due to incorrect deduplication — would violate the "no data loss" principle.

### 8.2 Client Role: Smart Decision-Maker

The client is responsible for deciding what to upload. Before uploading a file, the client queries the server for existing version metadata and compares against the local file. The client uploads only when appropriate.

This architecture places intelligence at the client level, where decisions can be made with full context (local file state, user activity, connection history). If the client makes a wrong decision and uploads unnecessarily, the server stores the version anyway — no harm done. If the client makes a wrong decision and skips an upload it shouldn't have, only that client is affected, and the issue self-corrects on the next change.

### 8.3 No Conflicts

Traditional synchronization systems face "conflicts" when the same file is modified on multiple machines. The system must decide which version wins, or ask the user to resolve the conflict.

Versioner has no conflicts because it preserves all versions. If Machine A has version X and Machine B has version Y, both versions are uploaded and stored. The server maintains complete history showing that Machine A uploaded X at time T1 and Machine B uploaded Y at time T2. The user can view this history and retrieve any version.

This design eliminates conflict resolution complexity. There is no "winner" — all versions are preserved. The user sees complete history and makes informed decisions about which version to use.

## 9. Client Connection States

### 9.1 State Model

The client operates in one of two states: disconnected or connected. The client never "fails" due to server unavailability — it simply remains in the disconnected state and retries indefinitely.

**Disconnected State:**
The client cannot reach the server. In this state, the client performs no file scanning and queues no uploads. The client periodically attempts to establish a connection. There is no timeout — the client will retry forever until the server becomes available.

While disconnected, the client displays its status clearly to the user. The user understands that synchronization is paused and will resume when connection is restored.

**Connected State:**
The client has an active connection to the server. In this state, the client performs file scanning, uploads changes, and receives real-time notifications. The client monitors the connection and transitions to disconnected state if the connection is lost.

### 9.2 Connection Lifecycle

When the client process starts, it begins in the disconnected state and immediately attempts to connect. Upon successful connection, the client performs reconnect synchronization (section 10), then enters normal operation.

During normal operation, the client periodically verifies the connection is alive. If the connection fails, the client transitions to disconnected state, pauses all synchronization activity, and begins retry attempts.

When connection is restored after a disconnection period, the client performs reconnect synchronization again. This catches any changes that occurred on the server (from other machines) while this client was offline.

### 9.3 Why Pause During Disconnection

The client pauses file scanning while disconnected rather than accumulating local changes. This design choice simplifies reconnection logic.

If the client scanned during disconnection, it would accumulate a queue of changes without knowing what happened on the server. Upon reconnection, the client would need to reconcile this accumulated queue against server state — a complex operation with edge cases.

By pausing during disconnection, reconnection is straightforward: the client compares current local state against current server state. There is no accumulated history to reconcile.

## 10. Reconnect Synchronization

### 10.1 Purpose

When a client connects (or reconnects after disconnection), it must synchronize its local state with the server. Files may have been modified locally while offline, and other machines may have uploaded new versions to the server. The client must determine what to upload and what updates are available.

### 10.2 Client-Driven Query

The server may contain millions of versions accumulated over time. Downloading all server metadata would be wasteful and slow. Instead, the client drives the comparison process:

1. The client scans its local files and gathers metadata: path, content hash, and modification time for each file.
2. The client sends this metadata to the server in a batch query.
3. The server checks each path against its version history and returns comparison results.
4. The client uses the results to decide what to upload and what to notify the user about.

This approach ensures the client only receives information about files it cares about.

### 10.3 Batch Comparison Protocol

The client sends a single request containing all local file metadata:

```
POST /compare
{
    "root": "project_docs",
    "files": [
        { "path": "readme.txt", "hash": "abc123...", "mtime": "2024-01-15T10:00:00" },
        { "path": "config.json", "hash": "def456...", "mtime": "2024-01-14T09:00:00" },
        ...
    ]
}
```

The server responds with comparison results for each file:

```
{
    "results": [
        { "path": "readme.txt", "matchFound": true },
        { "path": "config.json", "matchFound": false, "serverLatestMtime": "2024-01-16T11:00:00" },
        ...
    ],
    "serverOnlyPaths": [
        { "path": "notes.txt", "latestMtime": "2024-01-15T08:00:00" }
    ]
}
```

The `serverOnlyPaths` field lists files that exist on the server but were not in the client's query — files uploaded by other machines that this client has never seen.

### 10.4 Definition of "Same Version"

Two file states are considered the same version if they have identical content hash AND identical modification timestamp. The hash ensures byte-for-byte content match. The timestamp ensures the file state is exactly the same moment in time.

The server checks the client's (hash, mtime) pair against ALL versions in history for that file path — not just the latest version. This prevents duplicate uploads when a client reconnects with an older file that was already uploaded previously.

For example: Machine A uploads version 1, Machine B uploads version 2, then Machine A reconnects. Machine A's local file matches version 1 in history. Without checking all versions, Machine A would upload its file as version 3, creating an unnecessary duplicate of version 1.

### 10.5 Comparison Logic

For each local file, the client examines the server's response:

1. **matchFound is true:**
   This exact file state (hash + mtime) already exists in server history. Skip upload — nothing new to record. Update local scan state.

2. **matchFound is false, and local mtime > serverLatestMtime:**
   The local file has been modified more recently than any server version. Upload it to create a new version.

3. **matchFound is false, and serverLatestMtime >= local mtime:**
   The server has a version uploaded by another machine that is more recent than the local file. Do not upload — this would create a regression version. Instead, add this file to the pending updates list to notify the user.

4. **serverLatestMtime is null (no versions on server):**
   The file is new to the system. Upload it to create the first version.

For each path in serverOnlyPaths, add it to the pending updates list. The user can choose to download these files.

### 10.6 After Comparison

After comparison completes:

- Files marked for upload are queued and uploaded
- Local scan state is initialized with current file metadata
- Pending updates list is populated for user visibility
- Client subscribes to real-time notifications
- Normal operation begins

## 11. Normal Operation

### 11.1 Continuous Scanning

After reconnect synchronization completes, the client enters normal operation. The client scans local directories every 5 seconds, comparing each file against the local scan state (the state captured during the previous scan).

This is different from reconnect synchronization, which compares against server state. Normal operation compares against local state because the server comparison already happened at reconnect. Changes detected during normal operation are definitionally new — they occurred after reconnection.

### 11.2 Change Detection

For each file encountered during a scan, the client compares the file's current modification time and size against the values stored in the local scan state.

If the modification time or size has changed, the file is considered modified. The client reads the file content, computes the hash, and queues the file for upload. After upload completes, the scan state is updated with the new values.

If the modification time and size are unchanged, the file is considered unmodified. No action is taken.

### 11.3 Upload Processing

Changed files are added to an upload queue. A background worker processes this queue, reading each file's content, computing the hash, and sending the upload request to the server.

The server always stores the upload. The server returns a version ID confirming storage. The client updates its local scan state and removes the file from the upload queue.

If the upload fails due to network issues, the file remains in the queue and will be retried. If the connection is lost entirely, the client transitions to disconnected state and pauses.

## 12. Notification System

### 12.1 Purpose

Users need visibility into what versions exist on the server. When another machine uploads a new version, the user should know that an update is available. The notification system provides this visibility.

### 12.2 Two Notification Phases

Notifications are delivered through two mechanisms that work together:

**Reconnect Discovery:** When a client connects, the reconnect synchronization process identifies all files where the server has newer versions than the local files. These are added to the pending updates list in bulk.

**Real-Time Streaming:** While connected, the client receives immediate notification whenever another client uploads a new version. These notifications are added to the pending updates list as they arrive.

Together, these mechanisms ensure the user always knows what updates are available — both updates that occurred while disconnected (discovered at reconnect) and updates that occur in real-time (streamed while connected).

### 12.3 Real-Time Implementation

The server maintains a list of connected clients via persistent connections (WebSocket or Server-Sent Events). When any client uploads a version, the server broadcasts a notification to all OTHER connected clients.

The notification includes:

- File root name
- Relative path
- Version ID
- Modification timestamp
- Uploading machine name

Upon receiving a notification, the client adds an entry to its pending updates list. The client does not automatically download — it simply informs the user that an update is available.

### 12.4 Pending Updates List

The pending updates list is a client-side data structure tracking files where server has versions the user might want. Entries come from two sources: reconnect discovery and real-time notifications.

Each entry shows:

- File path
- Server version information (mtime, version ID, uploading machine)
- Local version information (if file exists locally)

The user interface displays this list, allowing the user to:

- Pull individual files
- Pull all pending updates
- Dismiss notifications they don't care about

### 12.5 No Automatic Download

The system never automatically downloads files. All downloads are user-initiated. This respects user control — the user may be actively editing a file and not want it overwritten, even if a newer version exists on the server.

The notification system informs; the user decides.

## 13. Download (Manual Pull)

### 13.1 User-Initiated Downloads

Downloading is always initiated by the user. The user views the pending updates list, selects files to download, and triggers the pull operation. The system never automatically overwrites local files.

### 13.2 Backup Before Download

Before downloading a file that exists locally, the client MUST upload the current local version to the server. This ensures no data is lost.

The user may have unsaved work or changes that haven't been uploaded yet. If the download overwrote the local file without backup, this work would be lost. By uploading first, the local state is preserved in server history regardless of what happens next.

This upload happens automatically as part of the download operation. The user clicks "Pull" and the system handles backup transparently.

### 13.3 Download Sequence

When the user requests to download a file:

1. **Check if local file exists.**
   If the file exists locally, proceed to step 2. If not, skip to step 4.

2. **Upload current local version (backup).**
   Read the local file, compute hash, upload to server. Wait for confirmation. This ensures the current local state is preserved in history.

3. **Verify backup succeeded.**
   If backup upload fails, abort the download. Do not overwrite local file without successful backup. Inform user of the failure.

4. **Download requested version from server.**
   Request the file content from the server. The request specifies which version to download (typically the latest, but user can choose any version from history).

5. **Write to local filesystem.**
   Replace the local file with the downloaded content. Set the file's modification time to match the server version's recorded mtime.

6. **Update local scan state.**
   Record the new file state (hash, mtime, size) in the local scan state. This prevents the downloaded file from being immediately re-uploaded on the next scan.

### 13.4 Preventing Re-Upload After Download

After downloading a file, the local scan state must reflect the downloaded file's state. Otherwise, the next scan would detect the file as "changed" (because its mtime differs from the pre-download state) and queue it for upload.

By updating the scan state immediately after download, the next scan sees: "This file has hash X and mtime Y. My scan state says hash X and mtime Y. No change." The file is correctly recognized as current.

### 13.5 Downloading Files Not Present Locally

For files that exist on server but not locally (uploaded by other machines), the backup step is skipped — there is nothing to backup. The download proceeds directly to fetching content and writing to the local filesystem.

After download, the file is added to local scan state. Future modifications to this file will be detected and uploaded normally.
