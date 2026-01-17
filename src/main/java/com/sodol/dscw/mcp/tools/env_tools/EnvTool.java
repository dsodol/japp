package com.sodol.dscw.mcp.tools.env_tools;

/**
 * Marker interface for build/run environment tools.
 *
 * <p>Tools implementing this interface handle:
 * <ul>
 *   <li>Compilation (compile, clean)</li>
 *   <li>Application launching (run, list_apps)</li>
 *   <li>Icon generation (generate_icon, png_to_ico)</li>
 *   <li>Process management (run_java_source, is_process_running, kill_process)</li>
 *   <li>HTTP requests (http_request)</li>
 * </ul>
 */
public interface EnvTool {
}
