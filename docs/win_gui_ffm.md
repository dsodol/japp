# win_gui FFM Bindings

## Overview

The `win_gui` framework uses Java FFM (Foreign Function & Memory API) to call Win32 APIs directly. FFM bindings are generated using `jextract` from Windows SDK headers.

## JAR Structure

All FFM bindings live in a single JAR: `lib/win_gui_ffm.jar`

```
lib/win_gui_ffm.jar
  com/sodol/win_gui/ffm/           <- Windows.h (user32, kernel32, gdi32)
  com/sodol/win_gui/ffm/comdlg32/  <- commdlg.h (common dialogs)
  com/sodol/win_gui/ffm/shell32/   <- shellapi.h (future)
  com/sodol/win_gui/ffm/ole32/     <- ole2.h (future)
```

Each DLL gets its own sub-package. The main package contains Windows.h which includes the core Win32 APIs.

## Source Reference

Generated sources are stored in `src_ref/` for reference only (not compiled):

```
src_ref/
  win_gui_ffm/           <- Windows.h sources
  win_gui_ffm_comdlg32/  <- comdlg32 sources
```

## Adding a New DLL

### Step 1: Add generate option to JExtractRunner

In `JExtractRunner.java`, add a new case and method:

```java
case "generate-newdll" -> generateNewDll();

protected void generateNewDll() throws Exception {
    List<String> cmd = new ArrayList<>();
    cmd.add(JEXTRACT.toString());
    cmd.add("--output");
    cmd.add(OUTPUT_DIR.toString());
    cmd.add("-t");
    cmd.add(TARGET_PACKAGE + ".newdll");  // Sub-package
    // ... include paths ...
    cmd.add("-l");
    cmd.add("newdll");
    cmd.add(WIN_SDK_UM.resolve("newdll.h").toString());
    runJextract(cmd);
}
```

### Step 2: Generate bindings

```
JExtractRunner generate-newdll
```

This generates Java sources to `src/main/java/com/sodol/win_gui/ffm/newdll/`.

### Step 3: Compile

Use MCP compile or your build tool to compile the new sources.

### Step 4: Update JAR

```
JExtractRunner updatejar newdll
```

This uses `jar uf` to add the new package to the existing JAR without touching existing contents.

### Step 5: Move sources to reference

```
move src\main\java\com\sodol\win_gui\ffm\newdll src_ref\win_gui_ffm_newdll
```

Sources are kept for reference but not compiled with the main project (the JAR contains the compiled classes).

## Available DLLs

| DLL | Header | Package | Description |
|-----|--------|---------|-------------|
| user32, kernel32, gdi32 | Windows.h | com.sodol.win_gui.ffm | Core Win32 APIs |
| comdlg32 | commdlg.h | com.sodol.win_gui.ffm.comdlg32 | Common dialogs (file open/save, font, color, print) |

## JExtractRunner Commands

| Command | Description |
|---------|-------------|
| `help` | Show jextract help |
| `generate` | Generate FFM bindings from Windows.h (main package) |
| `generate-comdlg32` | Generate FFM bindings for comdlg32.dll |
| `buildjar` | Build JAR from compiled FFM classes (initial build) |
| `updatejar <pkg>` | Add compiled sub-package to existing JAR |

## Workflow Summary

1. **Initial setup** (done once):
   - `JExtractRunner generate` - generates Windows.h bindings
   - Compile project
   - `JExtractRunner buildjar` - creates lib/win_gui_ffm.jar
   - Move sources to src_ref/win_gui_ffm/

2. **Adding a new DLL**:
   - Add `generate-<dllname>` option to JExtractRunner
   - `JExtractRunner generate-<dllname>` - generates to sub-package
   - Compile project
   - `JExtractRunner updatejar <dllname>` - adds to existing JAR
   - Move sources to src_ref/win_gui_ffm_<dllname>/

## Technical Notes

- jextract generates thousands of classes per DLL
- Windows.h alone produces ~5900 classes
- The single JAR approach keeps classpath simple
- `jar uf` adds files without modifying existing entries
- Sub-packages prevent class name collisions between DLLs
