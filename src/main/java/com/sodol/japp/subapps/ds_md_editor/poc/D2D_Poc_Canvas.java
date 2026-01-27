package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.infra.windows.D2D1;
import org.eclipse.swt.internal.win32.OS;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DS_CanvasBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;

/**
 * POC canvas demonstrating Direct2D rendering in an SWT context.
 *
 * <p>This canvas bypasses SWT's paint mechanism entirely and uses Direct2D
 * to render shapes directly to the window.</p>
 */
public class D2D_Poc_Canvas extends DS_CanvasBase {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // D2D resources (owned by this canvas)
    private final Arena arena;
    private MemorySegment factory;
    private MemorySegment renderTarget;
    private MemorySegment redBrush;
    private MemorySegment greenBrush;
    private MemorySegment blueBrush;
    private MemorySegment blackBrush;

    // State
    private boolean initialized = false;
    private int width;
    private int height;
    private int frameCount = 0;

    public D2D_Poc_Canvas(Composite parent, int style) {
        super(parent, style);
        this.arena = Arena.ofShared();

        // Get initial size
        var size = getSize();
        this.width = Math.max(size.x, 1);
        this.height = Math.max(size.y, 1);

        initD2D();
    }

    private void initD2D() {
        log.info("Initializing Direct2D...");

        // Create factory
        factory = D2D1.createFactory(arena);
        if (factory.equals(MemorySegment.NULL)) {
            log.error("Failed to create D2D factory");
            return;
        }
        log.info("D2D factory created: {}", factory);

        // Create render target
        createRenderTarget();

        if (renderTarget != null && !renderTarget.equals(MemorySegment.NULL)) {
            createBrushes();
            initialized = true;
            log.info("Direct2D initialized successfully");
        }
    }

    private void createRenderTarget() {
        if (factory == null || factory.equals(MemorySegment.NULL)) {
            return;
        }

        long hwnd = getHwnd();
        log.info("Creating render target for HWND: 0x{}, size: {}x{}", Long.toHexString(hwnd), width, height);

        renderTarget = D2D1.createHwndRenderTarget(factory, hwnd, width, height, arena);

        if (renderTarget.equals(MemorySegment.NULL)) {
            log.error("Failed to create render target");
        } else {
            log.info("Render target created: {}", renderTarget);
        }
    }

    private void createBrushes() {
        if (renderTarget == null || renderTarget.equals(MemorySegment.NULL)) {
            return;
        }

        redBrush = D2D1.createSolidColorBrush(renderTarget, 1.0f, 0.0f, 0.0f, 1.0f, arena);
        greenBrush = D2D1.createSolidColorBrush(renderTarget, 0.0f, 0.8f, 0.0f, 1.0f, arena);
        blueBrush = D2D1.createSolidColorBrush(renderTarget, 0.0f, 0.0f, 1.0f, 1.0f, arena);
        blackBrush = D2D1.createSolidColorBrush(renderTarget, 0.0f, 0.0f, 0.0f, 1.0f, arena);

        log.info("Brushes created - red: {}, green: {}, blue: {}, black: {}",
                redBrush, greenBrush, blueBrush, blackBrush);
    }

    @Override
    protected boolean handlePaint(long hwnd) {
        if (!initialized) {
            log.warn("handlePaint called but D2D not initialized");
            return false;  // Let SWT handle it
        }

        frameCount++;

        try (Arena tempArena = Arena.ofConfined()) {
            // Begin drawing
            D2D1.beginDraw(renderTarget);

            // Clear to light gray background
            D2D1.clear(renderTarget, 0.9f, 0.9f, 0.9f, 1.0f, tempArena);

            // Draw some test shapes
            drawTestContent(tempArena);

            // End drawing
            int hr = D2D1.endDraw(renderTarget);

            if (hr == D2D1.D2DERR_RECREATE_TARGET) {
                log.warn("Device lost, recreating render target...");
                recreateRenderTarget();
            } else if (hr < 0) {
                log.error("EndDraw failed: 0x{}", Integer.toHexString(hr));
            }
        }

        // CRITICAL: Validate the window to clear the dirty region.
        // Without this, Windows keeps sending WM_PAINT messages indefinitely.
        // See: https://learn.microsoft.com/en-us/windows/win32/direct2d/direct2d-quickstart
        OS.ValidateRect(hwnd, null);

        return true;  // We handled painting
    }

    private void drawTestContent(Arena tempArena) {
        // Start simple - just filled rectangles
        // Skip drawRectangle and drawLine for now (may have calling convention issues)
        try {
            if (redBrush != null && !redBrush.equals(MemorySegment.NULL)) {
                D2D1.fillRectangle(renderTarget, 20, 20, 120, 80, redBrush, tempArena);
            }

            if (greenBrush != null && !greenBrush.equals(MemorySegment.NULL)) {
                D2D1.fillRectangle(renderTarget, 140, 20, 240, 80, greenBrush, tempArena);
            }

            if (blueBrush != null && !blueBrush.equals(MemorySegment.NULL)) {
                D2D1.fillRectangle(renderTarget, 260, 20, 360, 80, blueBrush, tempArena);
            }
        } catch (Exception e) {
            log.error("Error in drawTestContent", e);
        }
        // DrawLine and DrawRectangle disabled for now - need to fix calling convention
    }

    @Override
    protected boolean handleEraseBackground(long hwnd, long hdc) {
        // D2D handles the background via Clear()
        return true;
    }

    @Override
    protected void handleResize(long hwnd, int newWidth, int newHeight) {
        if (newWidth <= 0 || newHeight <= 0) {
            return;
        }

        this.width = newWidth;
        this.height = newHeight;

        if (renderTarget != null && !renderTarget.equals(MemorySegment.NULL)) {
            try (Arena tempArena = Arena.ofConfined()) {
                int hr = D2D1.resize(renderTarget, newWidth, newHeight, tempArena);
                if (hr < 0) {
                    log.warn("Resize failed: 0x{}, recreating render target", Integer.toHexString(hr));
                    recreateRenderTarget();
                } else {
                    log.trace("Resized render target to {}x{}", newWidth, newHeight);
                }
            }
        }
    }

    private void recreateRenderTarget() {
        // Release old resources
        releaseBrushes();
        if (renderTarget != null && !renderTarget.equals(MemorySegment.NULL)) {
            D2D1.release(renderTarget);
        }

        // Recreate
        createRenderTarget();
        if (renderTarget != null && !renderTarget.equals(MemorySegment.NULL)) {
            createBrushes();
            initialized = true;
        } else {
            initialized = false;
        }
    }

    private void releaseBrushes() {
        if (redBrush != null) D2D1.release(redBrush);
        if (greenBrush != null) D2D1.release(greenBrush);
        if (blueBrush != null) D2D1.release(blueBrush);
        if (blackBrush != null) D2D1.release(blackBrush);
        redBrush = greenBrush = blueBrush = blackBrush = null;
    }

    @Override
    public void dispose() {
        log.info("Disposing D2D_Poc_Canvas (frames rendered: {})", frameCount);

        releaseBrushes();

        if (renderTarget != null && !renderTarget.equals(MemorySegment.NULL)) {
            D2D1.release(renderTarget);
            renderTarget = null;
        }

        if (factory != null && !factory.equals(MemorySegment.NULL)) {
            D2D1.release(factory);
            factory = null;
        }

        arena.close();
        initialized = false;

        super.dispose();
    }

    /**
     * Returns the number of frames rendered.
     */
    public int getFrameCount() {
        return frameCount;
    }
}
