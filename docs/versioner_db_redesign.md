# Versioner Database Redesign

## 1. Overview

The file storage schema uses three tables:

| Table | Purpose |
|-------|---------|
| **dirs** | Directory hierarchy with soft delete |
| **files** | File metadata with pointer to latest version |
| **versions** | Linked list of file content versions |

The `file_roots` table remains as configuration (name, description, ignore patterns). Each root has a corresponding root-level entry in `dirs`.

---

## 2. Schema

### 2.1 dirs

```sql
CREATE TABLE dirs (
    dir_id          SERIAL PRIMARY KEY,
    root_id         INT NOT NULL,           -- References file_roots.id
    parent_id       INT,                    -- References dirs.dir_id, NULL = root-level
    name            VARCHAR(255) NOT NULL,  -- Directory name segment
    is_deleted      BOOLEAN DEFAULT FALSE,
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_dirs_root ON dirs(root_id);
CREATE INDEX idx_dirs_parent ON dirs(parent_id);
```

**Columns:**
- `dir_id` — Primary key
- `root_id` — Which file root this directory belongs to
- `parent_id` — Parent directory, NULL for root-level directories
- `name` — Directory name (just this segment, e.g., "subfolder")
- `is_deleted` — Soft delete flag
- `created_at` — When first seen

### 2.2 files

```sql
CREATE TABLE files (
    file_id         SERIAL PRIMARY KEY,
    dir_id          INT NOT NULL,           -- References dirs.dir_id
    name            VARCHAR(255) NOT NULL,  -- Filename
    last_version_id BIGINT,                 -- References versions.version_id, NULL until first version
    is_deleted      BOOLEAN DEFAULT FALSE,
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_files_dir ON files(dir_id);
```

**Columns:**
- `file_id` — Primary key
- `dir_id` — Parent directory
- `name` — Filename (e.g., "readme.txt")
- `last_version_id` — Pointer to most recent version (head of version chain)
- `is_deleted` — Soft delete flag
- `created_at` — When first seen

### 2.3 versions

```sql
CREATE TABLE versions (
    version_id          BIGSERIAL PRIMARY KEY,
    file_id             INT NOT NULL,       -- References files.file_id
    prev_version_id     BIGINT,             -- References versions.version_id, NULL = first version
    content             BYTEA NOT NULL,
    content_hash        CHAR(64) NOT NULL,  -- SHA-256 hex
    size_bytes          BIGINT NOT NULL,
    file_modified_at    TIMESTAMP,          -- From client filesystem
    client_ip           INET,
    machine_name        VARCHAR(255),
    server_received_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_versions_file ON versions(file_id);
```

**Columns:**
- `version_id` — Primary key
- `file_id` — Which file this version belongs to
- `prev_version_id` — Previous version in chain, NULL for first version
- `content` — File bytes
- `content_hash` — SHA-256 hex string (64 chars)
- `size_bytes` — Content size
- `file_modified_at` — File modification time from client filesystem
- `client_ip` — Uploader IP address
- `machine_name` — Uploader machine name (COMPUTERNAME)
- `server_received_at` — When server stored this version

---

## 3. Relationships

```
file_roots (config)
    │
    └── dirs (root_id → file_roots.id)
            │
            ├── dirs (parent_id → dirs.dir_id)  -- subdirectories
            │
            └── files (dir_id → dirs.dir_id)
                    │
                    └── versions (file_id → files.file_id)
                            │
                            └── versions (prev_version_id → versions.version_id)
```

**No foreign key constraints.** Referential integrity is maintained in application code. This simplifies:
- Circular references (files ↔ versions)
- Bulk operations
- Schema flexibility

---

## 4. Version Chain

Each file maintains a linked list of versions:

```
file (file_id=1)
│
└── last_version_id = 3
        │
        ▼
    version_id=3 (prev=2) ← HEAD (latest)
        │
        ▼
    version_id=2 (prev=1)
        │
        ▼
    version_id=1 (prev=NULL) ← FIRST (oldest)
```

**To get latest version:**
```sql
SELECT v.* FROM files f
JOIN versions v ON v.version_id = f.last_version_id
WHERE f.file_id = ?
```

**To get version history (newest first):**
```sql
WITH RECURSIVE history AS (
    SELECT v.* FROM versions v WHERE v.version_id = (
        SELECT last_version_id FROM files WHERE file_id = ?
    )
    UNION ALL
    SELECT v.* FROM versions v
    JOIN history h ON v.version_id = h.prev_version_id
)
SELECT * FROM history;
```

---

## 5. Upload Flow

When uploading a file (e.g., `root/docs/readme.txt`):

### Step 1: Ensure directory chain exists

```
Find or create: root-level dir for this file_root
Find or create: "docs" dir with parent = root-level dir
```

### Step 2: Find or create file

```sql
-- Look for existing file
SELECT file_id, last_version_id FROM files
WHERE dir_id = ? AND name = 'readme.txt' AND is_deleted = FALSE;

-- If not found, insert
INSERT INTO files (dir_id, name, last_version_id)
VALUES (?, 'readme.txt', NULL)
RETURNING file_id;
```

### Step 3: Insert version

```sql
INSERT INTO versions (file_id, prev_version_id, content, content_hash, size_bytes, ...)
VALUES (?, current_last_version_id, ?, ?, ?, ...)
RETURNING version_id;
```

### Step 4: Update file to point to new version

```sql
UPDATE files SET last_version_id = ? WHERE file_id = ?;
```

---

## 6. Example Data

After uploading `project/docs/readme.txt` twice:

**dirs:**
| dir_id | root_id | parent_id | name | is_deleted |
|--------|---------|-----------|------|------------|
| 1 | 1 | NULL | "" | false |
| 2 | 1 | 1 | "docs" | false |

**files:**
| file_id | dir_id | name | last_version_id | is_deleted |
|---------|--------|------|-----------------|------------|
| 1 | 2 | "readme.txt" | 2 | false |

**versions:**
| version_id | file_id | prev_version_id | content_hash | size_bytes |
|------------|---------|-----------------|--------------|------------|
| 1 | 1 | NULL | abc123... | 1024 |
| 2 | 1 | 1 | def456... | 1100 |
