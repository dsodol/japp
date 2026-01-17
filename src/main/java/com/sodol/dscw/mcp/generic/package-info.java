/**
 * MCP (Model Context Protocol) server implementations.
 *
 * <h2>Transport</h2>
 * <p>All servers in this package implement <b>Streamable HTTP</b> transport
 * (MCP protocol version 2025-03-26). This is a request/response model:
 * <ul>
 *   <li>Client POSTs JSON-RPC request</li>
 *   <li>Server returns JSON-RPC response</li>
 * </ul>
 *
 * <p>The deprecated HTTP+SSE transport (2024-11-05) used persistent connections
 * with server push. Streamable HTTP replaced this with a simpler model that
 * works with standard HTTP infrastructure (proxies, load balancers, etc.).
 *
 * <h2>Server Hierarchy</h2>
 * <pre>
 * McpServerStandalone     — Base HTTP server, local tool execution
 *   └─ McpServerBackend   — Adds proxy registration capability
 *        └─ McpServerStdio — Adds stdio transport for CLI integration
 *
 * McpServerProxy          — Aggregates backends, forwards tool calls
 *
 * McpStdioRelay           — Stdio-to-HTTP relay (no local tools)
 * </pre>
 *
 * <h2>Key Classes</h2>
 * <ul>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpServerStandalone} — Base HTTP server</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpServerBackend} — Backend with proxy registration</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpServerStdio} — Stdio + HTTP server</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpServerProxy} — Proxy aggregator</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpStdioRelay} — Pure stdio-to-HTTP relay</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpContext} — Isolated tool context</li>
 *   <li>{@link com.sodol.dscw.mcp.generic.McpEndpointHandler} — Protocol implementation</li>
 * </ul>
 */
package com.sodol.dscw.mcp.generic;
