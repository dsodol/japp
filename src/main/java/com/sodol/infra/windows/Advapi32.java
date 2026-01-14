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

    // Method handles
    private static final MethodHandle credReadW;
    private static final MethodHandle credFree;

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
}
