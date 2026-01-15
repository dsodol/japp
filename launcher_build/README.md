# Custom Java Launchers

Builds javaw-style executables with custom name, icon, and AppUserModelID for taskbar pinning.

## Project Structure

```
<project-root>/
├── launcher_build/           <- this
│   ├── template/
│   │   ├── main.c
│   │   └── app.rc
│   ├── build.ps1
│   └── build.cmd
├── data_runtime/
│   └── launcher_build_out/   <- intermediate files
├── data/
│   ├── apps.json
│   └── icons/
├── DSBaseApp.exe             <- output
├── DSBaseApp.ini             <- output (args for pinned exe)
└── ...
```

## Usage

```
cd launcher_build
build.cmd
```

Script auto-detects Visual Studio using vswhere.

## apps.json Format

```json
{
  "key": {
    "mainClass": "com.example.MyApp",
    "title": "My App",
    "icon": "data/icons/myapp.ico",
    "cli": true,
    "args": "--set-icon"
  }
}
```

- `mainClass` - exe name taken from class name, also used as AppUserModelID
- `title` - short name for dialogs/file properties (default: exe name)
- `icon` - path relative to project root (optional)
- `cli` - `true` for console app (default: GUI, no console window)
- `args` - extra arguments appended to command line (optional)

Note: JSON doesn't support comments. Use `"_comment": "..."` fields if needed.

## Output

For each app:
- `<n>.exe` - the launcher executable
- `<n>.ini` - args file (read by exe automatically)

Command line format in ini:
```
--enable-native-access=ALL-UNNAMED -cp "<path>\lib\*;<path>\out" <mainClass> --wd "<path>" [args]
```

**Args merging:** ini args + command line args are merged. Command line is appended after ini.

**Taskbar pinning:** Pin the exe directly. It reads args from the .ini file.

## --console Flag

GUI apps (without `cli: true`) can be run with `--console` to show stdout/stderr:

```
DSBaseApp.exe --console
```

This allocates a console window at runtime (or attaches to parent console if run from cmd).

## --no-ini Flag

Skip loading the ini file entirely:

```
DSBaseApp.exe --no-ini -cp "..." com.example.Main
```

Useful when external tools (like IDE debuggers) provide the full command line.

## How It Works

The launcher finds jli.dll by checking JAVA_HOME first, then PATH.

**System properties set by launcher:**
- `launcher.exe` - full path to the exe
- `launcher.cmdline` - full merged command line
