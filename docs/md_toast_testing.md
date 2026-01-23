# MD Toast Editor — Test Suite

**Permission:** If I ask you to run the tests, YOU HAVE MY PERMISSION TO RUN THE APP.

**Reference:** [Debug API Manual](debug_api_manual.md) — Documents all available automation endpoints.

**Test Reports:** All test run results must be documented in `test_reports/` directory (named with date/time).

**Test Directory:** `C:\Users\dsodo\project\2026\japp\data_runtime\md_toast_test_dir`
- No other directory may be used for file operations during testing
- May copy .md files from `docs/` as test data
- Clean up test files after each test

**Test Run Policy:**
- The goal of a test run is to **document failures only** — no code changes during testing
- Failure of a test case should **not stop the test run** unless it is impossible to continue
- All failures are recorded in the test report for later analysis and fixing

---

## Table of Contents

- [1. Test Cases](#1-test-cases)
- [2. Test Execution Protocol](#2-test-execution-protocol)
- [3. Standard Preconditions](#3-standard-preconditions)
- [4. Phase 1: Infrastructure Tests](#4-phase-1-infrastructure-tests)
  - [4.1. TEST-001: Create via Toolbar](#41-test-001-create-via-toolbar)
  - [4.2. TEST-003: Open from FB2 (context menu)](#42-test-003-open-from-fb2-context-menu)
  - [4.3. TEST-007: Save Loaded Dirty](#43-test-007-save-loaded-dirty)
  - [4.4. TEST-015: Close New Dirty - Discard](#44-test-015-close-new-dirty---discard)
  - [4.5. TEST-021: Edit Marks Dirty](#45-test-021-edit-marks-dirty)

---

## 1. Test Cases

The authoritative list of all test cases. Each test is defined here first; detailed elaborations follow in Section 4.

### 1.1. Create

| ID | Name | Description |
|----|------|-------------|
| TEST-001 | Create via Toolbar | Toolbar button creates untitled document in clean state |
| TEST-002 | Create via Menu | File → New → Markdown Editor creates untitled document |

### 1.2. Open

| ID | Name | Description |
|----|------|-------------|
| TEST-003 | Open from FB2 (context menu) | Right-click → Edit in Markdown Editor opens file |
| TEST-004 | Open Already Open (deduplication) | Opening same file via context menu activates existing editor |

### 1.3. Save

| ID | Name | Description |
|----|------|-------------|
| TEST-006 | Save New Dirty | Save on new dirty document triggers Save As dialog |
| TEST-007 | Save Loaded Dirty | Save on loaded dirty document writes to file |
| TEST-008 | Save Loaded Clean | Save on loaded clean document is no-op |
| TEST-009 | Save via Menu | File → Save works when editor focused |

### 1.4. Save As

| ID | Name | Description |
|----|------|-------------|
| TEST-010 | Save As New Document | Save As on new document creates file |
| TEST-011 | Save As Loaded Document | Save As on loaded document creates copy |
| TEST-012 | Save As Cancel | Canceling Save As leaves document unchanged |

### 1.5. Close

| ID | Name | Description |
|----|------|-------------|
| TEST-013 | Close New Clean | Close new clean document, no prompt |
| TEST-014 | Close New Dirty - Save | Close new dirty, choose Save, Save As dialog |
| TEST-015 | Close New Dirty - Discard | Close new dirty, choose Discard, closes |
| TEST-016 | Close New Dirty - Cancel | Close new dirty, choose Cancel, stays open |
| TEST-017 | Close Loaded Clean | Close loaded clean document, no prompt |
| TEST-018 | Close Loaded Dirty - Save | Close loaded dirty, choose Save, saves and closes |
| TEST-019 | Close Loaded Dirty - Discard | Close loaded dirty, choose Discard, closes |
| TEST-020 | Close Loaded Dirty - Cancel | Close loaded dirty, choose Cancel, stays open |

### 1.6. Dirty Tracking

| ID | Name | Description |
|----|------|-------------|
| TEST-021 | Edit Marks Dirty | Typing in editor adds asterisk to title |
| TEST-022 | Save Clears Dirty | Saving removes asterisk from title |
| TEST-023 | New Document Starts Clean | New document has no asterisk |

### 1.7. Multiple Editors

| ID | Name | Description |
|----|------|-------------|
| TEST-024 | Two Editors Open | Can open two different files simultaneously |
| TEST-025 | Focus Switch | Clicking different editor changes focus |
| TEST-026 | Close One of Multiple | Closing one doesn't affect others |

### 1.8. App Exit

| ID | Name | Description |
|----|------|-------------|
| TEST-027 | Exit No Dirty | Exit with all clean documents, no prompt |
| TEST-028 | Exit One Dirty - Save | Exit with dirty doc, Save, saves and exits |
| TEST-029 | Exit One Dirty - Discard | Exit with dirty doc, Discard, exits |
| TEST-030 | Exit One Dirty - Cancel | Exit with dirty doc, Cancel, aborts exit |
| TEST-031 | Exit Multiple Dirty | Exit with multiple dirty, prompted for each |

### 1.9. Persistence

| ID | Name | Description |
|----|------|-------------|
| TEST-032 | Frame Restored | Pinned editor restored after app restart |
| TEST-033 | Restore Missing File | Graceful handling when restored file is gone |

### 1.10. Error Handling

| ID | Name | Description |
|----|------|-------------|
| TEST-034 | Open Nonexistent | Attempting to open deleted file shows error |
| TEST-035 | Save Failure | Save failure shows error, document stays dirty |

**Total: 34 test cases**

---

## 2. Test Execution Protocol

Each test follows this structure:

1. **Preconditions** — State required before test starts
2. **Setup** — Actions to prepare test environment (copy files, etc.)
3. **Steps** — Actions with expected immediate results
4. **Verification** — Observable outcomes to confirm success
5. **Cleanup** — Restore state for subsequent tests

**Pass criteria:** All verification items confirmed.

**Fail criteria:** Any verification item not met, or unexpected error/dialog.

**Important:** All interactions must use mouse clicks on UI controls, not keyboard shortcuts. This ensures we test actual UI behavior, not shortcut implementations.

---

## 3. Standard Preconditions

Before each test, ensure:

1. **App is running** — Check `/api/status` returns `alive: true`
2. **App is in foreground** — If `active: false`, call `/api/window/activate` and verify `active: true`
3. **FileBrowser2 navigated to test directory** — `md_toast_test_dir` visible in FB2
4. **No MD Toast Editor frames open** — Clean slate
5. **Take baseline screenshot** — Capture initial state for comparison

---

## 4. Phase 1: Infrastructure Tests

### 4.1. TEST-001: Create via Toolbar

**Purpose:** Verify that clicking the toolbar button creates a new untitled markdown document in clean state.

**Preconditions:**
- Standard preconditions met
- No MD Toast Editor frames currently open

**Setup:**
- None required

**Steps:**
1. Locate the MD toolbar button (has MD icon, tooltip "New Markdown Editor")
2. Click the button
3. Wait for frame to appear and editor to initialize (WebView loads)

**Verification:**
- [ ] New tab appears in CENTER_LEFT panel
- [ ] Tab title is exactly "Untitled.md"
- [ ] No asterisk (*) prefix on tab title — document must be clean on creation
- [ ] Editor area is visible and ready
- [ ] No error dialogs appeared

**Cleanup:**
- Close the frame (click X on tab)
- Verify NO unsaved changes prompt appears (document is clean)
- Confirm frame is removed from panel

---

### 4.2. TEST-003: Open from FB2 (context menu)

**Purpose:** Verify that right-clicking a .md file in FileBrowser2 and selecting "Edit in Markdown Editor" opens it in the MD Toast Editor with correct content and clean state.

**Preconditions:**
- Standard preconditions met
- No MD Toast Editor frames currently open

**Setup:**
- Copy any .md file from `docs/` to `md_toast_test_dir/test_open.md`

**Steps:**
1. Locate `test_open.md` in FileBrowser2
2. Right-click the file to open context menu
3. Click "Edit in Markdown Editor" menu item
4. Wait for editor to open and content to load

**Verification:**
- [ ] New tab appears in CENTER_LEFT panel
- [ ] Tab title is exactly "test_open.md" (filename, no path)
- [ ] No asterisk (*) prefix — document is clean after load
- [ ] Editor content matches file content
- [ ] No error dialogs appeared

**Cleanup:**
- Close the frame (click X on tab)
- Verify NO unsaved changes prompt appears
- Delete `md_toast_test_dir/test_open.md`

---

### 4.3. TEST-007: Save Loaded Dirty

**Purpose:** Verify that saving a loaded dirty document writes changes to the file and clears the dirty flag.

**Preconditions:**
- Standard preconditions met

**Setup:**
- Copy any .md file from `docs/` to `md_toast_test_dir/test_save.md`
- Open `test_save.md` by double-clicking in FB2
- Verify editor shows clean state (no asterisk)

**Steps:**
1. Click inside the editor content area
2. Type some text (e.g., "TEST MODIFICATION")
3. Verify asterisk appears in tab title (*test_save.md)
4. Click File menu → Save (or Save toolbar button if exists)
5. Wait for save to complete

**Verification:**
- [ ] Asterisk removed from tab title after save
- [ ] Tab title is exactly "test_save.md" (clean)
- [ ] File on disk contains the modification (read file to verify)
- [ ] No error dialogs appeared

**Cleanup:**
- Close the frame (click X on tab)
- Verify NO unsaved changes prompt appears (document is clean)
- Delete `md_toast_test_dir/test_save.md`

---

### 4.4. TEST-015: Close New Dirty - Discard

**Purpose:** Verify that closing a new dirty document with Discard option closes without saving.

**Preconditions:**
- Standard preconditions met
- No MD Toast Editor frames currently open

**Setup:**
- Create new document (click MD toolbar button)
- Verify tab title is "Untitled.md" (clean)

**Steps:**
1. Click inside the editor content area
2. Type some text (e.g., "UNSAVED CONTENT")
3. Verify asterisk appears in tab title (*Untitled.md)
4. Click X button on the tab to close
5. Unsaved changes dialog should appear
6. Click "Discard" (or "No" depending on dialog)

**Verification:**
- [ ] Unsaved changes prompt appeared
- [ ] After clicking Discard, frame is closed
- [ ] No file was created in test directory
- [ ] No error dialogs appeared

**Cleanup:**
- Confirm frame is removed from panel
- No file cleanup needed (nothing was saved)

---

### 4.5. TEST-021: Edit Marks Dirty

**Purpose:** Verify that typing in the editor marks the document as dirty (asterisk appears in title).

**Preconditions:**
- Standard preconditions met
- No MD Toast Editor frames currently open

**Setup:**
- Create new document (click MD toolbar button)
- Verify tab title is exactly "Untitled.md" (no asterisk)

**Steps:**
1. Click inside the editor content area to focus it
2. Type a single character (e.g., "X")
3. Observe the tab title

**Verification:**
- [ ] Tab title changes to "*Untitled.md" (asterisk appears)
- [ ] Asterisk is prefix, not suffix
- [ ] Change happens immediately after typing, not delayed

**Cleanup:**
- Close the frame (click X on tab)
- Click Discard on the unsaved changes prompt
- Confirm frame is removed
