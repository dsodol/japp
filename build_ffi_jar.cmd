@echo off
setlocal

echo === Building WebView2 FFI JAR ===

set PROJ_DIR=%~dp0
set FFI_CLASSES=%PROJ_DIR%out\dev\webview2\ffi
set JAR_FILE=%PROJ_DIR%lib\webview2-ffi.jar

REM Check if compiled classes exist
if not exist "%FFI_CLASSES%" (
    echo ERROR: FFI classes not found in out/. Run compile first.
    exit /b 1
)

echo Creating JAR from compiled classes...
jar cf "%JAR_FILE%" -C "%PROJ_DIR%out" dev\webview2\ffi

if errorlevel 1 (
    echo ERROR: JAR creation failed
    exit /b 1
)

echo.
echo === SUCCESS ===
echo JAR created: %JAR_FILE%
echo.
echo To complete the migration:
echo   1. Delete source: rmdir /s /q "%PROJ_DIR%src\main\java\dev\webview2\ffi"
echo   2. Recompile to verify: compile (MCP)
echo.

endlocal
