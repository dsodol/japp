package com.sodol.dscw.mcp.tools.debug_tools;

/**
 * Marker interface for JDWP debugger tools.
 *
 * <p>Tools implementing this interface provide:
 * <ul>
 *   <li>Connection management (connect, disconnect, status)</li>
 *   <li>Execution control (suspend, resume, continue)</li>
 *   <li>Stepping (step_over, step_into, step_out)</li>
 *   <li>Breakpoints (break, breaks, delete)</li>
 *   <li>Inspection (threads, stack, frame, locals, eval)</li>
 * </ul>
 *
 * <p>All debug tools share state via {@link DebugSession}.
 */
public interface DebugTool {
}
