# MD Toast Editor — Test Suite

**Reference:** [Debug API Manual](debug_api_manual.md) — Documents all available automation endpoints.

**Test Reports:** All test run results must be documented in `test_reports/` directory (named with date/time).

## Table of Contents

- [1. Test Cases](#1-test-cases)
- [2. Test Execution Protocol](#2-test-execution-protocol)
- [3. Standard Preconditions](#3-standard-preconditions)
- [4. Phase 1: Infrastructure Tests](#4-phase-1-infrastructure-tests)
  - [4.1. TEST-001: Create New Document](#41-test-001-create-new-document)

---

## 1. Test Cases

The authoritative list of all test cases. Each test is defined here first; detailed elaborations follow in later sections.

| ID | Name | Description |
|----|------|-------------|
| TEST-001 | Create New Document | Toolbar button creates untitled document in clean state |

---

## 2. Test Execution Protocol

Each test follows this structure:

1. **Preconditions** — State required before test starts
2. **Steps** — Actions with expected immediate results
3. **Verification** — Observable outcomes to confirm success
4. **Cleanup** — Restore state for subsequent tests

**Pass criteria:** All verification items confirmed.

**Fail criteria:** Any verification item not met, or unexpected error/dialog.

**Important:** All interactions must use mouse clicks on UI controls, not keyboard shortcuts. This ensures we test actual UI behavior, not shortcut implementations.

---

## 3. Standard Preconditions

Before each test, ensure:

1. **App is running** — Check `/api/status` returns `alive: true`
2. **App is in foreground** — If `active: false`, call `/api/window/activate` and verify `active: true`
3. **Take baseline screenshot** — Capture initial state for comparison

---

## 4. Phase 1: Infrastructure Tests

### 4.1. TEST-001: Create New Document

**Purpose:** Verify that clicking the toolbar button creates a new untitled markdown document in clean state.

**Preconditions:**
- Standard preconditions met
- No MD Toast Editor frames currently open

**Steps:**
1. Locate the MD toolbar button (has MD icon or "MD" text, tooltip mentions "Markdown Editor")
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
