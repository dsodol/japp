/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 */

/**
 * WebView2 browser integration for Java using the Foreign Function & Memory API.
 * 
 * <h2>Overview</h2>
 * <p>This package provides Java bindings to Microsoft's WebView2 browser control
 * using Java's Foreign Function & Memory (FFM) API. No JNI code is required.</p>
 * 
 * <h2>Key Classes</h2>
 * <table border="1">
 *   <tr><th>Class</th><th>Description</th></tr>
 *   <tr>
 *     <td>{@link com.sodol.poc.webview2.WebView2Browser}</td>
 *     <td>High-level browser wrapper with navigation and lifecycle management</td>
 *   </tr>
 *   <tr>
 *     <td>{@link com.sodol.poc.webview2.WebView2Panel}</td>
 *     <td>SWT Composite that hosts WebView2</td>
 *   </tr>
 *   <tr>
 *     <td>{@link com.sodol.poc.webview2.ComCallback}</td>
 *     <td>Base class for COM callback implementations</td>
 *   </tr>
 *   <tr>
 *     <td>{@link com.sodol.poc.webview2.WebView2Demo}</td>
 *     <td>Demo application with resizable panels</td>
 *   </tr>
 * </table>
 * 
 * <h2>Architecture</h2>
 * <pre>
 * ┌─────────────────────────────────────────────────────────────┐
 * │                   Your Application                          │
 * ├─────────────────────────────────────────────────────────────┤
 * │  WebView2Panel / WebView2Browser (High-level Java API)      │
 * ├─────────────────────────────────────────────────────────────┤
 * │  ComCallback, EnvironmentCompletedHandler, etc.             │
 * │  (COM callback implementations via FFM upcalls)             │
 * ├─────────────────────────────────────────────────────────────┤
 * │  dev.webview2.ffi.* (jextract-generated bindings)           │
 * ├─────────────────────────────────────────────────────────────┤
 * │  java.lang.foreign (FFM API)                                │
 * ├─────────────────────────────────────────────────────────────┤
 * │  WebView2Loader.dll → WebView2 Runtime                      │
 * └─────────────────────────────────────────────────────────────┘
 * </pre>
 * 
 * <h2>Requirements</h2>
 * <ul>
 *   <li>Java 22 or later (FFM is a standard feature)</li>
 *   <li>Windows 10 or 11 (x64)</li>
 *   <li>WebView2 Runtime (usually pre-installed on Windows 10/11)</li>
 *   <li>WebView2Loader.dll from Microsoft WebView2 SDK</li>
 *   <li>SWT for Windows x64 (for UI integration)</li>
 * </ul>
 * 
 * <h2>Quick Start</h2>
 * <pre>{@code
 * // In your SWT application:
 * WebView2Panel panel = new WebView2Panel(shell, SWT.NONE);
 * panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
 * 
 * shell.open();
 * 
 * panel.initialize()
 *     .thenRun(() -> panel.navigate("https://www.google.com"))
 *     .exceptionally(ex -> {
 *         System.err.println("Error: " + ex.getMessage());
 *         return null;
 *     });
 * }</pre>
 * 
 * <h2>Running the Demo</h2>
 * <pre>
 * build.bat
 * run.bat
 * </pre>
 * 
 * <h2>Debug Mode</h2>
 * <p>Enable verbose logging with:</p>
 * <pre>
 * java -Dwebview2.debug=true ...
 * </pre>
 * 
 * @author Sodol POC Team
 * @version 1.0
 * @since Java 22
 */
package com.sodol.poc.webview2;
