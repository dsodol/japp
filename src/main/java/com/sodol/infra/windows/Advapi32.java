package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

/**
 * FFM bindings to Windows advapi32.dll for credential management.
 * Requires Java 22+ (FFM API is stable).
 *
 * Used to read Git credentials from Windows Credential Manager,
 * enabling JGit to authenticate without user prompts.
 */
public final class Advapi32 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup ADVAPI32;

    // Constants
    public static final int CRED_TYPE_GENERIC = 1;

    // CREDENTIALW struct layout for x64 (80 bytes total)
    // See: https://learn.microsoft.com/en-us/windows/win32/api/wincred/ns-wincred-credentialw
    public static final StructLayout CREDENTIALW = MemoryLayout.structLayout(
        ValueLayout.JAVA_INT.withName("Flags"),              // offset 0
        ValueLayout.JAVA_INT.withName("Type"),               // offset 4
        ValueLayout.ADDRESS.withName("TargetName"),          // offset 8
        ValueLayout.ADDRESS.withName("Comment"),             // offset 16
        ValueLayout.JAVA_LONG.withName("LastWritten"),       // offset 24 (FILETIME as 64-bit)
        ValueLayout.JAVA_INT.withName("CredentialBlobSize"), // offset 32
        MemoryLayout.paddingLayout(4),                       // offset 36 (alignment padding)
        ValueLayout.ADDRESS.withName("CredentialBlob"),      // offset 40
        ValueLayout.JAVA_INT.withName("Persist"),            // offset 48
        ValueLayout.JAVA_INT.withName("AttributeCount"),     // offset 52
        ValueLayout.ADDRESS.withName("Attributes"),          // offset 56
        ValueLayout.ADDRESS.withName("TargetAlias"),         // offset 64
        ValueLayout.ADDRESS.withName("UserName")             // offset 72
    );

    // Offsets for direct field access
    private static final long OFFSET_CREDENTIAL_BLOB_SIZE = 32;
    private static final long OFFSET_CREDENTIAL_BLOB = 40;
    private static final long OFFSET_USERNAME = 72;

    // Registry constants
    public static final long HKEY_CURRENT_USER = 0x80000001L;
    public static final long HKEY_LOCAL_MACHINE = 0x80000002L;
    public static final int KEY_WRITE = 0x20006;
    public static final int KEY_READ = 0x20019;
    public static final int REG_SZ = 1;
    public static final int REG_EXPAND_SZ = 2;
    public static final int ERROR_SUCCESS = 0;

    // Additional registry constants
    public static final int REG_DWORD = 4;
    public static final int ERROR_NO_MORE_ITEMS = 259;

    // Method handles
    private static final MethodHandle credReadW;
    private static final MethodHandle credFree;
    private static final MethodHandle regCreateKeyExW;
    private static final MethodHandle regSetValueExW;
    private static final MethodHandle regCloseKey;
    private static final MethodHandle regDeleteKeyW;
    private static final MethodHandle regOpenKeyExW;
    private static final MethodHandle regEnumKeyExW;
    private static final MethodHandle regQueryValueExW;

    static {
        ADVAPI32 = SymbolLookup.libraryLookup("advapi32", Arena.global());

        // BOOL CredReadW(LPCWSTR TargetName, DWORD Type, DWORD Flags, PCREDENTIALW *Credential)
        credReadW = LINKER.downcallHandle(
            ADVAPI32.find("CredReadW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,      // BOOL return
                ValueLayout.ADDRESS,       // TargetName (LPCWSTR)
                ValueLayout.JAVA_INT,      // Type (DWORD)
                ValueLayout.JAVA_INT,      // Flags (DWORD)
                ValueLayout.ADDRESS        // Credential (PCREDENTIALW*)
            )
        );

        // void CredFree(PVOID Buffer)
        credFree = LINKER.downcallHandle(
            ADVAPI32.find("CredFree").orElseThrow(),
            FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)
        );

        // LSTATUS RegCreateKeyExW(HKEY hKey, LPCWSTR lpSubKey, DWORD Reserved, LPWSTR lpClass,
        //   DWORD dwOptions, REGSAM samDesired, LPSECURITY_ATTRIBUTES lpSecurityAttributes,
        //   PHKEY phkResult, LPDWORD lpdwDisposition)
        regCreateKeyExW = LINKER.downcallHandle(
            ADVAPI32.find("RegCreateKeyExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.ADDRESS,     // LPCWSTR lpSubKey
                ValueLayout.JAVA_INT,    // DWORD Reserved
                ValueLayout.ADDRESS,     // LPWSTR lpClass (NULL)
                ValueLayout.JAVA_INT,    // DWORD dwOptions
                ValueLayout.JAVA_INT,    // REGSAM samDesired
                ValueLayout.ADDRESS,     // LPSECURITY_ATTRIBUTES (NULL)
                ValueLayout.ADDRESS,     // PHKEY phkResult
                ValueLayout.ADDRESS      // LPDWORD lpdwDisposition (NULL)
            )
        );

        // LSTATUS RegSetValueExW(HKEY hKey, LPCWSTR lpValueName, DWORD Reserved,
        //   DWORD dwType, const BYTE* lpData, DWORD cbData)
        regSetValueExW = LINKER.downcallHandle(
            ADVAPI32.find("RegSetValueExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.ADDRESS,     // LPCWSTR lpValueName
                ValueLayout.JAVA_INT,    // DWORD Reserved
                ValueLayout.JAVA_INT,    // DWORD dwType
                ValueLayout.ADDRESS,     // const BYTE* lpData
                ValueLayout.JAVA_INT     // DWORD cbData
            )
        );

        // LSTATUS RegCloseKey(HKEY hKey)
        regCloseKey = LINKER.downcallHandle(
            ADVAPI32.find("RegCloseKey").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG)
        );

        // LSTATUS RegDeleteKeyW(HKEY hKey, LPCWSTR lpSubKey)
        regDeleteKeyW = LINKER.downcallHandle(
            ADVAPI32.find("RegDeleteKeyW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.ADDRESS      // LPCWSTR lpSubKey
            )
        );

        // LSTATUS RegOpenKeyExW(HKEY hKey, LPCWSTR lpSubKey, DWORD ulOptions, REGSAM samDesired, PHKEY phkResult)
        regOpenKeyExW = LINKER.downcallHandle(
            ADVAPI32.find("RegOpenKeyExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.ADDRESS,     // LPCWSTR lpSubKey
                ValueLayout.JAVA_INT,    // DWORD ulOptions
                ValueLayout.JAVA_INT,    // REGSAM samDesired
                ValueLayout.ADDRESS      // PHKEY phkResult
            )
        );

        // LSTATUS RegEnumKeyExW(HKEY hKey, DWORD dwIndex, LPWSTR lpName, LPDWORD lpcchName,
        //   LPDWORD lpReserved, LPWSTR lpClass, LPDWORD lpcchClass, PFILETIME lpftLastWriteTime)
        regEnumKeyExW = LINKER.downcallHandle(
            ADVAPI32.find("RegEnumKeyExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.JAVA_INT,    // DWORD dwIndex
                ValueLayout.ADDRESS,     // LPWSTR lpName
                ValueLayout.ADDRESS,     // LPDWORD lpcchName
                ValueLayout.ADDRESS,     // LPDWORD lpReserved (NULL)
                ValueLayout.ADDRESS,     // LPWSTR lpClass (NULL)
                ValueLayout.ADDRESS,     // LPDWORD lpcchClass (NULL)
                ValueLayout.ADDRESS      // PFILETIME lpftLastWriteTime (NULL)
            )
        );

        // LSTATUS RegQueryValueExW(HKEY hKey, LPCWSTR lpValueName, LPDWORD lpReserved,
        //   LPDWORD lpType, LPBYTE lpData, LPDWORD lpcbData)
        regQueryValueExW = LINKER.downcallHandle(
            ADVAPI32.find("RegQueryValueExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // LSTATUS return
                ValueLayout.JAVA_LONG,   // HKEY hKey
                ValueLayout.ADDRESS,     // LPCWSTR lpValueName
                ValueLayout.ADDRESS,     // LPDWORD lpReserved (NULL)
                ValueLayout.ADDRESS,     // LPDWORD lpType
                ValueLayout.ADDRESS,     // LPBYTE lpData
                ValueLayout.ADDRESS      // LPDWORD lpcbData
            )
        );
    }

    private Advapi32() {}

    /**
     * Credential data returned from Windows Credential Manager.
     *
     * @param userName       The username (may be empty for some credential types)
     * @param credentialBlob The credential data (typically a password or PAT token)
     */
    public record Credential(String userName, String credentialBlob) {}

    /**
     * Read a credential from Windows Credential Manager.
     *
     * @param targetName The target name (e.g., "git:https://github.com")
     * @return The credential if found, null otherwise
     */
    public static Credential readCredential(String targetName) {
        try (Arena arena = Arena.ofConfined()) {
            // Allocate UTF-16LE null-terminated string for targetName
            MemorySegment targetNameSegment = allocateWideString(arena, targetName);

            // Allocate pointer to receive CREDENTIALW*
            MemorySegment ppCredential = arena.allocate(ValueLayout.ADDRESS);

            // Call CredReadW
            int result = (int) credReadW.invokeExact(
                targetNameSegment,
                CRED_TYPE_GENERIC,
                0,  // Flags (reserved, must be 0)
                ppCredential
            );

            if (result == 0) {
                // CredReadW failed - credential not found or error
                return null;
            }

            // Get the CREDENTIALW pointer
            MemorySegment pCredential = ppCredential.get(ValueLayout.ADDRESS, 0);
            if (pCredential.address() == 0) {
                return null;
            }

            try {
                // Reinterpret the pointer to access the struct
                MemorySegment credStruct = pCredential.reinterpret(CREDENTIALW.byteSize());

                // Read UserName (LPWSTR at offset 72)
                MemorySegment userNamePtr = credStruct.get(ValueLayout.ADDRESS, OFFSET_USERNAME);
                String userName = readWideString(userNamePtr);

                // Read CredentialBlob size (DWORD at offset 32)
                int blobSize = credStruct.get(ValueLayout.JAVA_INT, OFFSET_CREDENTIAL_BLOB_SIZE);

                // Read CredentialBlob (LPBYTE at offset 40)
                MemorySegment blobPtr = credStruct.get(ValueLayout.ADDRESS, OFFSET_CREDENTIAL_BLOB);
                String credentialBlob = "";
                if (blobPtr.address() != 0 && blobSize > 0) {
                    // CredentialBlob is UTF-16LE bytes, NOT null-terminated
                    MemorySegment blobSegment = blobPtr.reinterpret(blobSize);
                    byte[] blobBytes = blobSegment.toArray(ValueLayout.JAVA_BYTE);
                    credentialBlob = new String(blobBytes, StandardCharsets.UTF_16LE);
                }

                return new Credential(userName, credentialBlob);

            } finally {
                // Must call CredFree to release the credential buffer
                CredFree(pCredential);
            }

        } catch (Throwable t) {
            throw new RuntimeException("CredReadW failed", t);
        }
    }

    /**
     * Free memory allocated by CredRead.
     */
    private static void CredFree(MemorySegment buffer) {
        try {
            credFree.invokeExact(buffer);
        } catch (Throwable t) {
            throw new RuntimeException("CredFree failed", t);
        }
    }

    /**
     * Allocate a UTF-16LE null-terminated string in the given arena.
     */
    private static MemorySegment allocateWideString(Arena arena, String str) {
        byte[] bytes = str.getBytes(StandardCharsets.UTF_16LE);
        // Allocate space for string + null terminator (2 bytes for wide char)
        MemorySegment segment = arena.allocate(bytes.length + 2);
        segment.copyFrom(MemorySegment.ofArray(bytes));
        // Null terminator is already zero-initialized by allocate()
        return segment;
    }

    /**
     * Read a null-terminated UTF-16LE string from native memory.
     */
    private static String readWideString(MemorySegment ptr) {
        if (ptr.address() == 0) {
            return "";
        }

        // Reinterpret with a reasonable max size to read characters
        // We'll read up to 1024 characters (2048 bytes) to find null terminator
        MemorySegment segment = ptr.reinterpret(2048);

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 1024; i++) {
            char c = segment.get(ValueLayout.JAVA_CHAR, i * 2L);
            if (c == 0) {
                break;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // ================================
    // Registry Functions
    // ================================

    /**
     * Create or open a registry key.
     *
     * @param hKey      Root key (HKEY_CURRENT_USER or HKEY_LOCAL_MACHINE)
     * @param subKey    Subkey path
     * @param samDesired Access rights (KEY_WRITE, KEY_READ)
     * @return Handle to the key, or 0 on failure
     */
    public static long RegCreateKey(long hKey, String subKey, int samDesired) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment subKeyStr = allocateWideString(arena, subKey);
            MemorySegment phkResult = arena.allocate(ValueLayout.JAVA_LONG);

            int status = (int) regCreateKeyExW.invokeExact(
                hKey,
                subKeyStr,
                0,  // Reserved
                MemorySegment.NULL,  // lpClass
                0,  // dwOptions (REG_OPTION_NON_VOLATILE)
                samDesired,
                MemorySegment.NULL,  // lpSecurityAttributes
                phkResult,
                MemorySegment.NULL   // lpdwDisposition
            );

            if (status != ERROR_SUCCESS) {
                return 0;
            }

            return phkResult.get(ValueLayout.JAVA_LONG, 0);
        } catch (Throwable t) {
            throw new RuntimeException("RegCreateKeyExW failed", t);
        }
    }

    /**
     * Set a string value in a registry key.
     *
     * @param hKey      Handle to open key
     * @param valueName Value name
     * @param value     String value to set
     * @param type      REG_SZ or REG_EXPAND_SZ
     * @return true on success
     */
    public static boolean RegSetString(long hKey, String valueName, String value, int type) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment valueNameStr = allocateWideString(arena, valueName);

            // Value data must include null terminator, in bytes
            byte[] valueBytes = value.getBytes(StandardCharsets.UTF_16LE);
            MemorySegment valueData = arena.allocate(valueBytes.length + 2);
            valueData.copyFrom(MemorySegment.ofArray(valueBytes));

            int status = (int) regSetValueExW.invokeExact(
                hKey,
                valueNameStr,
                0,  // Reserved
                type,
                valueData,
                valueBytes.length + 2  // Include null terminator
            );

            return status == ERROR_SUCCESS;
        } catch (Throwable t) {
            throw new RuntimeException("RegSetValueExW failed", t);
        }
    }

    /**
     * Close a registry key handle.
     */
    public static void RegCloseKey(long hKey) {
        if (hKey == 0) return;
        try {
            int ignored = (int) regCloseKey.invokeExact(hKey);
        } catch (Throwable t) {
            throw new RuntimeException("RegCloseKey failed", t);
        }
    }

    /**
     * Delete a registry key.
     *
     * @param hKey   Root key
     * @param subKey Subkey to delete
     * @return true on success
     */
    public static boolean RegDeleteKey(long hKey, String subKey) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment subKeyStr = allocateWideString(arena, subKey);
            int status = (int) regDeleteKeyW.invokeExact(hKey, subKeyStr);
            return status == ERROR_SUCCESS;
        } catch (Throwable t) {
            throw new RuntimeException("RegDeleteKeyW failed", t);
        }
    }

    /**
     * Open an existing registry key.
     *
     * @param hKey       Root key (HKEY_CURRENT_USER or HKEY_LOCAL_MACHINE)
     * @param subKey     Subkey path
     * @param samDesired Access rights (KEY_READ, KEY_WRITE)
     * @return Handle to the key, or 0 on failure
     */
    public static long RegOpenKey(long hKey, String subKey, int samDesired) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment subKeyStr = allocateWideString(arena, subKey);
            MemorySegment phkResult = arena.allocate(ValueLayout.JAVA_LONG);

            int status = (int) regOpenKeyExW.invokeExact(
                hKey,
                subKeyStr,
                0,  // ulOptions (reserved)
                samDesired,
                phkResult
            );

            if (status != ERROR_SUCCESS) {
                return 0;
            }

            return phkResult.get(ValueLayout.JAVA_LONG, 0);
        } catch (Throwable t) {
            throw new RuntimeException("RegOpenKeyExW failed", t);
        }
    }

    /**
     * Enumerate subkeys of an open registry key.
     *
     * @param hKey  Handle to open key
     * @param index Index of subkey to enumerate (0-based)
     * @return Subkey name, or null if no more items or error
     */
    public static String RegEnumKey(long hKey, int index) {
        try (Arena arena = Arena.ofConfined()) {
            // Allocate buffer for key name (max 256 chars)
            MemorySegment nameBuffer = arena.allocate(512);  // 256 wide chars
            MemorySegment nameSize = arena.allocate(ValueLayout.JAVA_INT);
            nameSize.set(ValueLayout.JAVA_INT, 0, 256);

            int status = (int) regEnumKeyExW.invokeExact(
                hKey,
                index,
                nameBuffer,
                nameSize,
                MemorySegment.NULL,  // lpReserved
                MemorySegment.NULL,  // lpClass
                MemorySegment.NULL,  // lpcchClass
                MemorySegment.NULL   // lpftLastWriteTime
            );

            if (status == ERROR_NO_MORE_ITEMS) {
                return null;
            }
            if (status != ERROR_SUCCESS) {
                return null;
            }

            int actualSize = nameSize.get(ValueLayout.JAVA_INT, 0);
            return readWideStringN(nameBuffer, actualSize);
        } catch (Throwable t) {
            throw new RuntimeException("RegEnumKeyExW failed", t);
        }
    }

    /**
     * Read a string value from registry.
     *
     * @param hKey      Handle to open key
     * @param valueName Value name (null for default value)
     * @return String value, or null if not found or not a string
     */
    public static String RegQueryString(long hKey, String valueName) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment valueNameStr = valueName != null
                ? allocateWideString(arena, valueName)
                : MemorySegment.NULL;

            // First call to get size
            MemorySegment dataSize = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment dataType = arena.allocate(ValueLayout.JAVA_INT);

            int status = (int) regQueryValueExW.invokeExact(
                hKey,
                valueNameStr,
                MemorySegment.NULL,  // lpReserved
                dataType,
                MemorySegment.NULL,  // lpData (get size only)
                dataSize
            );

            if (status != ERROR_SUCCESS) {
                return null;
            }

            int type = dataType.get(ValueLayout.JAVA_INT, 0);
            if (type != REG_SZ && type != REG_EXPAND_SZ) {
                return null;  // Not a string
            }

            int size = dataSize.get(ValueLayout.JAVA_INT, 0);
            if (size <= 0) {
                return "";
            }

            // Second call to get data
            MemorySegment dataBuffer = arena.allocate(size);
            status = (int) regQueryValueExW.invokeExact(
                hKey,
                valueNameStr,
                MemorySegment.NULL,
                dataType,
                dataBuffer,
                dataSize
            );

            if (status != ERROR_SUCCESS) {
                return null;
            }

            // Convert UTF-16LE to string (exclude null terminator)
            int charCount = (size / 2) - 1;
            if (charCount < 0) charCount = 0;
            return readWideStringN(dataBuffer, charCount);
        } catch (Throwable t) {
            throw new RuntimeException("RegQueryValueExW failed", t);
        }
    }

    /**
     * Read a DWORD value from registry.
     *
     * @param hKey      Handle to open key
     * @param valueName Value name
     * @return DWORD value, or -1 if not found or not a DWORD
     */
    public static int RegQueryDword(long hKey, String valueName) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment valueNameStr = allocateWideString(arena, valueName);
            MemorySegment dataSize = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment dataType = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment dataBuffer = arena.allocate(4);  // DWORD = 4 bytes

            dataSize.set(ValueLayout.JAVA_INT, 0, 4);

            int status = (int) regQueryValueExW.invokeExact(
                hKey,
                valueNameStr,
                MemorySegment.NULL,  // lpReserved
                dataType,
                dataBuffer,
                dataSize
            );

            if (status != ERROR_SUCCESS) {
                return -1;
            }

            int type = dataType.get(ValueLayout.JAVA_INT, 0);
            if (type != REG_DWORD) {
                return -1;  // Not a DWORD
            }

            return dataBuffer.get(ValueLayout.JAVA_INT, 0);
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * Set a DWORD value in registry.
     *
     * @param hKey      Handle to open key
     * @param valueName Value name
     * @param value     DWORD value to set
     * @return true on success
     */
    public static boolean RegSetDword(long hKey, String valueName, int value) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment valueNameStr = allocateWideString(arena, valueName);
            MemorySegment valueData = arena.allocate(ValueLayout.JAVA_INT);
            valueData.set(ValueLayout.JAVA_INT, 0, value);

            int status = (int) regSetValueExW.invokeExact(
                hKey,
                valueNameStr,
                0,  // Reserved
                REG_DWORD,
                valueData,
                4   // DWORD size
            );

            return status == ERROR_SUCCESS;
        } catch (Throwable t) {
            throw new RuntimeException("RegSetValueExW failed", t);
        }
    }

    /**
     * Read a fixed-length wide string.
     */
    private static String readWideStringN(MemorySegment segment, int charCount) {
        StringBuilder sb = new StringBuilder(charCount);
        for (int i = 0; i < charCount; i++) {
            char c = segment.get(ValueLayout.JAVA_CHAR, i * 2L);
            if (c == 0) break;
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Register an AppUserModelID for toast notifications.
     * Creates registry entries under HKCU\Software\Classes\AppUserModelId\{AUMID}
     *
     * @param aumid       AppUserModelID (max 129 chars)
     * @param displayName Display name shown in notifications
     * @param iconPath    Path to icon file (can be null)
     * @return true on success
     */
    public static boolean registerToastAumid(String aumid, String displayName, String iconPath) {
        String keyPath = "Software\\Classes\\AppUserModelId\\" + aumid;

        long hKey = RegCreateKey(HKEY_CURRENT_USER, keyPath, KEY_WRITE);
        if (hKey == 0) {
            return false;
        }

        try {
            boolean success = true;

            // DisplayName (required)
            success &= RegSetString(hKey, "DisplayName", displayName, REG_SZ);

            // IconUri (optional but recommended)
            if (iconPath != null && !iconPath.isEmpty()) {
                success &= RegSetString(hKey, "IconUri", iconPath, REG_EXPAND_SZ);
            }

            return success;
        } finally {
            RegCloseKey(hKey);
        }
    }

    /**
     * Unregister an AppUserModelID for toast notifications.
     */
    public static boolean unregisterToastAumid(String aumid) {
        String keyPath = "Software\\Classes\\AppUserModelId\\" + aumid;
        return RegDeleteKey(HKEY_CURRENT_USER, keyPath);
    }
}
