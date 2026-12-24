package com.termux.privileged;


import java.util.concurrent.CompletableFuture;

/**
 * Abstraction interface for privileged operations backend.
 * 
 * This interface provides a unified API for performing operations that require
 * elevated privileges (root/ADB), with automatic fallback to shell/rish when
 * Shizuku is not available.
 * 
 * Implementations:
 * - ShizukuBackend: Uses Shizuku for privileged operations
 * - ShellBackend: Falls back to shell/rish commands
 */
public interface PrivilegedBackend {
    
    /**
     * Backend type enumeration
     */
    enum Type {
        SHIZUKU,    // Shizuku with Sui support
        SHELL,      // Shell/rish fallback
        NONE        // No privileged backend available
    }
    
    /**
     * Check if the backend is available and ready for use
     * @return true if backend is operational
     */
    boolean isAvailable();
    
    /**
     * Get the backend type
     * @return The type of this backend
     */
    Type getType();
    
    /**
     * Check if the backend has the required permissions
     * @return true if permissions are granted
     */
    boolean hasPermission();
    
    /**
     * Execute a shell command with elevated privileges
     * @param command Command to execute
     * @return CompletableFuture with command output
     */
    CompletableFuture<String> executeCommand(String command);
    
    /**
     * Cleanup resources when backend is no longer needed
     */
    void cleanup();

    /**
     * Mask credentials, file paths and package names in a command string before it is logged.
     * <p>
     * Credentials are masked first, so that a secret containing dots is redacted whole rather
     * than being chewed up by the package-name rule below it.
     */
    static String maskSensitiveCommand(String command) {
        if (command == null) return null;
        return command
            // scheme://user:secret@host
            .replaceAll("([a-zA-Z][a-zA-Z0-9+.-]*://)[^\\s:@/]+:[^\\s@/]+@", "$1<credentials>@")
            // curl-style -u user:secret / --user user:secret
            .replaceAll("(?i)((?:^|\\s)(?:-u|--user)[=\\s])\\S+", "$1<credentials>")
            // --password=secret, --token secret, --api-key=secret, ...
            .replaceAll("(?i)((?:--)(?:password|passwd|token|api-?key|access-key|secret-key|secret|auth|credentials?)[=\\s])\\S+", "$1<credentials>")
            // PASSWORD=secret, GH_TOKEN=secret, MY_API_KEY=secret, ...
            .replaceAll("(?i)(\\b\\w*(?:password|passwd|token|secret|api_?key|credential)\\w*=)\\S+", "$1<credentials>")
            // Authorization: Bearer <secret> / Basic <secret>
            .replaceAll("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9+/=._~-]+", "$1 <credentials>")
            .replaceAll("/[\\w/.-]+\\.apk", "<apk>")
            .replaceAll("[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+", "<package>");
    }
}