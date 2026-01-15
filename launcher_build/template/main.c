/*
 * Custom Java Launcher
 * Name: {{EXE_NAME}}
 * AppUserModelID: {{APP_ID}}
 */

#include <windows.h>
#include <stdlib.h>
#include <stdio.h>
#include <shlobj.h>

{{SUBSYSTEM_DEFINE}}

typedef int (WINAPI *JLI_Launch_t)(
    int argc, char **argv,
    int jargc, const char **jargv,
    int appclassc, const char **appclassv,
    const char *fullversion,
    const char *dotversion,
    const char *pname,
    const char *lname,
    unsigned char javaargs,
    unsigned char cpwildcard,
    unsigned char javaw,
    int ergo
);

static void SetAppId(void) {
    SetCurrentProcessExplicitAppUserModelID(L"{{APP_ID}}");
}

/* Parse args from ini line into argv array */
static int ParseIniArgs(char *line, char **argv, int maxArgs) {
    int argc = 0;
    char *p = line;
    int inQuote = 0;
    
    while (*p && argc < maxArgs - 1) {
        /* Skip whitespace */
        while (*p == ' ' || *p == '\t') p++;
        if (!*p) break;
        
        /* Start of arg */
        if (*p == '"') {
            inQuote = 1;
            p++;
            argv[argc++] = p;
            while (*p && !(*p == '"' && inQuote)) p++;
        } else {
            argv[argc++] = p;
            while (*p && *p != ' ' && *p != '\t') p++;
        }
        
        if (*p) {
            *p = '\0';
            p++;
        }
    }
    argv[argc] = NULL;
    return argc;
}

/* Read args from ini file, returns new argv (caller must free) */
static char** ReadIniArgs(int *outArgc) {
    char iniPath[MAX_PATH];
    char *lastDot;
    FILE *f;
    static char line[8192];
    static char* argv[256];
    
    *outArgc = 0;
    
    /* Build ini path: same dir as exe, same name but .ini */
    GetModuleFileNameA(NULL, iniPath, MAX_PATH);
    lastDot = strrchr(iniPath, '.');
    if (lastDot) {
        strcpy(lastDot, ".ini");
    } else {
        strcat(iniPath, ".ini");
    }
    
    f = fopen(iniPath, "r");
    if (!f) return NULL;
    
    /* Read first non-empty line */
    while (fgets(line, sizeof(line), f)) {
        /* Trim newline */
        char *nl = strchr(line, '\n');
        if (nl) *nl = '\0';
        nl = strchr(line, '\r');
        if (nl) *nl = '\0';
        
        /* Skip empty lines and comments */
        if (line[0] == '\0' || line[0] == '#' || line[0] == ';') continue;
        
        fclose(f);
        
        /* argv[0] is exe name */
        GetModuleFileNameA(NULL, iniPath, MAX_PATH); /* reuse buffer */
        argv[0] = iniPath;
        *outArgc = 1 + ParseIniArgs(line, argv + 1, 254);
        return argv;
    }
    
    fclose(f);
    return NULL;
}

/* Merge ini args with command line args. Command line appended after ini. */
static char** MergeArgs(char **iniArgv, int iniArgc, char **cmdArgv, int cmdArgc, int *outArgc) {
    static char* merged[512];
    int i, j = 0;
    
    /* Copy ini args (including argv[0]) */
    for (i = 0; i < iniArgc && j < 510; i++) {
        merged[j++] = iniArgv[i];
    }
    
    /* Append command line args (skip argv[0]) */
    for (i = 1; i < cmdArgc && j < 510; i++) {
        merged[j++] = cmdArgv[i];
    }
    
    merged[j] = NULL;
    *outArgc = j;
    return merged;
}

/* Build launcher info properties and prepend to argv */
static char** PrependLauncherInfo(char **argv, int *argc) {
    static char exeProp[MAX_PATH + 32];
    static char cmdlineProp[8192];
    static char* newArgv[512];
    char exePath[MAX_PATH];
    int i, j = 0;
    
    /* Get exe path */
    GetModuleFileNameA(NULL, exePath, MAX_PATH);
    snprintf(exeProp, sizeof(exeProp), "-Dlauncher.exe=%s", exePath);
    
    /* Build command line from argv */
    cmdlineProp[0] = '\0';
    strcat(cmdlineProp, "-Dlauncher.cmdline=");
    for (i = 0; i < *argc; i++) {
        if (i > 0) strcat(cmdlineProp, " ");
        /* Quote if contains space */
        if (strchr(argv[i], ' ')) {
            strcat(cmdlineProp, "\"");
            strcat(cmdlineProp, argv[i]);
            strcat(cmdlineProp, "\"");
        } else {
            strcat(cmdlineProp, argv[i]);
        }
    }
    
    /* Build new argv: exe, props, then original args (skip argv[0]) */
    newArgv[j++] = argv[0];
    newArgv[j++] = exeProp;
    newArgv[j++] = cmdlineProp;
    for (i = 1; i < *argc && j < 510; i++) {
        newArgv[j++] = argv[i];
    }
    newArgv[j] = NULL;
    *argc = j;
    
    return newArgv;
}

/* Check for --console flag and remove it from argv */
static int CheckAndRemoveConsoleFlag(int *argc, char **argv) {
    int i, j;
    int found = 0;
    
    for (i = 1; i < *argc; i++) {
        if (strcmp(argv[i], "--console") == 0) {
            found = 1;
            /* Shift remaining args down */
            for (j = i; j < *argc - 1; j++) {
                argv[j] = argv[j + 1];
            }
            (*argc)--;
            argv[*argc] = NULL;
            i--; /* Check same position again */
        }
    }
    return found;
}

/* Check for --no-ini flag and remove it from argv */
static int CheckAndRemoveNoIniFlag(int *argc, char **argv) {
    int i, j;
    int found = 0;
    
    for (i = 1; i < *argc; i++) {
        if (strcmp(argv[i], "--no-ini") == 0) {
            found = 1;
            /* Shift remaining args down */
            for (j = i; j < *argc - 1; j++) {
                argv[j] = argv[j + 1];
            }
            (*argc)--;
            argv[*argc] = NULL;
            i--; /* Check same position again */
        }
    }
    return found;
}

/* Allocate console and redirect stdout/stderr */
static void EnableConsole(void) {
    /* Try to attach to parent console first (e.g., cmd.exe) */
    if (!AttachConsole(ATTACH_PARENT_PROCESS)) {
        /* No parent console, create new one */
        AllocConsole();
    }
    
    /* Redirect stdout */
    freopen("CONOUT$", "w", stdout);
    setvbuf(stdout, NULL, _IONBF, 0);
    
    /* Redirect stderr */
    freopen("CONOUT$", "w", stderr);
    setvbuf(stderr, NULL, _IONBF, 0);
    
    /* Redirect stdin */
    freopen("CONIN$", "r", stdin);
}

/* Debug log buffer - only written on failure */
static char debugLog[8192];
static int debugLogPos = 0;

static void DebugLog(const char *fmt, ...) {
    va_list args;
    va_start(args, fmt);
    debugLogPos += vsnprintf(debugLog + debugLogPos, 
                             sizeof(debugLog) - debugLogPos, 
                             fmt, args);
    va_end(args);
}

static void WriteDebugLog(void) {
    FILE *f = fopen("_jli_debug.log", "w");
    if (f) {
        fputs(debugLog, f);
        fclose(f);
    }
}

static HMODULE LoadJLI(void) {
    char path[MAX_PATH];
    char jliPath[MAX_PATH];
    HMODULE jli = NULL;
    char *javaHome;
    char *pathEnv;
    char *pathCopy;
    char *dir;
    DWORD attrs;
    
    DebugLog("LoadJLI: Starting search for jli.dll\n");
    
    /* Try 1: JAVA_HOME */
    javaHome = getenv("JAVA_HOME");
    if (javaHome && javaHome[0]) {
        DebugLog("LoadJLI: JAVA_HOME = %s\n", javaHome);
        
        snprintf(jliPath, MAX_PATH, "%s\\bin\\jli.dll", javaHome);
        DebugLog("LoadJLI: Trying %s\n", jliPath);
        
        attrs = GetFileAttributesA(jliPath);
        if (attrs != INVALID_FILE_ATTRIBUTES) {
            jli = LoadLibraryA(jliPath);
            if (jli) {
                DebugLog("LoadJLI: SUCCESS from JAVA_HOME\n");
                return jli;
            }
            DebugLog("LoadJLI: LoadLibrary failed, error %lu\n", GetLastError());
        } else {
            DebugLog("LoadJLI: FILE DOES NOT EXIST\n");
        }
    } else {
        DebugLog("LoadJLI: JAVA_HOME not set\n");
    }
    
    /* Try 2: Search PATH for java.exe */
    pathEnv = getenv("PATH");
    if (!pathEnv) {
        DebugLog("LoadJLI: PATH not set\n");
        WriteDebugLog();
        return NULL;
    }
    
    pathCopy = _strdup(pathEnv);
    if (!pathCopy) {
        WriteDebugLog();
        return NULL;
    }
    
    DebugLog("LoadJLI: Searching PATH for java.exe\n");
    
    dir = strtok(pathCopy, ";");
    while (dir) {
        snprintf(path, MAX_PATH, "%s\\java.exe", dir);
        attrs = GetFileAttributesA(path);
        
        if (attrs != INVALID_FILE_ATTRIBUTES) {
            DebugLog("LoadJLI: Found java.exe at %s\n", path);
            
            /* Try jli.dll in same dir */
            snprintf(jliPath, MAX_PATH, "%s\\jli.dll", dir);
            DebugLog("LoadJLI: Trying %s\n", jliPath);
            
            attrs = GetFileAttributesA(jliPath);
            if (attrs != INVALID_FILE_ATTRIBUTES) {
                jli = LoadLibraryA(jliPath);
                if (jli) {
                    free(pathCopy);
                    DebugLog("LoadJLI: SUCCESS from PATH\n");
                    return jli;
                }
                DebugLog("LoadJLI: LoadLibrary failed, error %lu\n", GetLastError());
            } else {
                DebugLog("LoadJLI: FILE DOES NOT EXIST\n");
            }
        }
        
        dir = strtok(NULL, ";");
    }
    
    free(pathCopy);
    DebugLog("LoadJLI: FAILED - jli.dll not found\n");
    WriteDebugLog();
    return NULL;
}

#ifdef JAVAW
int WINAPI WinMain(HINSTANCE inst, HINSTANCE prev, LPSTR cmdline, int show) {
    int argc = __argc;
    char **argv = __argv;
    unsigned char isJavaw = 1;
#else
int main(int argc, char **argv) {
    unsigned char isJavaw = 0;
#endif

    HMODULE jli;
    JLI_Launch_t JLI_Launch;
    int iniArgc;
    char **iniArgv;
    int cmdArgc = argc;
    char **cmdArgv = argv;
    int wantConsole = 0;
    int skipIni = 0;
    
    SetAppId();
    
    /* Check for --no-ini flag first (on original command line) */
    skipIni = CheckAndRemoveNoIniFlag(&argc, argv);
    cmdArgc = argc;
    cmdArgv = argv;
    
    /* Check for ini file - if found and not skipped, merge with command line */
    if (!skipIni) {
        iniArgv = ReadIniArgs(&iniArgc);
        if (iniArgv && iniArgc > 0) {
            argv = MergeArgs(iniArgv, iniArgc, cmdArgv, cmdArgc, &argc);
        }
    }
    
    /* Add launcher info as system properties */
    argv = PrependLauncherInfo(argv, &argc);
    
    /* Check for --console flag */
    wantConsole = CheckAndRemoveConsoleFlag(&argc, argv);
    
#ifdef JAVAW
    /* For GUI app, --console flag enables console output */
    if (wantConsole) {
        EnableConsole();
        isJavaw = 0; /* Tell JVM to behave like java.exe */
    }
#endif
    
    jli = LoadJLI();
    if (!jli) {
        MessageBoxA(NULL, 
            "Failed to load jli.dll\n\n"
            "Make sure java.exe is in your PATH or set JAVA_HOME.\n"
            "Check the _jli_debug.log file for details.",
            "{{APP_TITLE}}", MB_OK | MB_ICONERROR);
        return 1;
    }
    
    JLI_Launch = (JLI_Launch_t)GetProcAddress(jli, "JLI_Launch");
    if (!JLI_Launch) {
        MessageBoxA(NULL, 
            "Failed to find JLI_Launch in jli.dll",
            "{{APP_TITLE}}", MB_OK | MB_ICONERROR);
        return 1;
    }
    
    return JLI_Launch(
        argc, argv,
        0, NULL,
        0, NULL,
        "",
        "",
        "{{EXE_NAME}}",
        "{{EXE_NAME}}",
        0,
        1,
        isJavaw,
        0
    );
}
