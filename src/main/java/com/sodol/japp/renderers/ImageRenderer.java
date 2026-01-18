package com.sodol.japp.renderers;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Image renderer with zoom and scroll support.
 *
 * Displays images with configurable zoom level (25% - 400%).
 * Scrollbars appear when image exceeds panel size.
 * Reusable in any context - knows nothing about QuickView.
 */
public class ImageRenderer extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int MIN_ZOOM = 25;
    private static final int MAX_ZOOM = 400;
    private static final int ZOOM_STEP = 25;

    private final ScrolledComposite scrolled;
    private final Canvas canvas;
    private Image image;
    private ImageData imageData;
    private int zoomPercent = 100;

    // Original image dimensions
    private int originalWidth;
    private int originalHeight;

    /**
     * Create an image renderer displaying the given file.
     *
     * @param parent Parent composite
     * @param file   Image file to display
     */
    public ImageRenderer(Composite parent, Path file) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        // Create scrolled composite for scrollbars
        scrolled = new ScrolledComposite(this, SWT.H_SCROLL | SWT.V_SCROLL);
        scrolled.setExpandHorizontal(true);
        scrolled.setExpandVertical(true);

        // Create canvas for image drawing
        canvas = new Canvas(scrolled, SWT.DOUBLE_BUFFERED);
        scrolled.setContent(canvas);

        // Load image
        try {
            image = new Image(getDisplay(), file.toString());
            Rectangle bounds = image.getBounds();
            originalWidth = bounds.width;
            originalHeight = bounds.height;
            imageData = image.getImageData();
            log.trace("ImageRenderer created for: {} ({}x{})", file.getFileName(), originalWidth, originalHeight);
        } catch (Exception e) {
            log.error("Failed to load image: {}", file, e);
            originalWidth = 0;
            originalHeight = 0;
        }

        // Paint handler
        canvas.addPaintListener(this::paintImage);

        // Set initial size
        updateCanvasSize();

        // Dispose listener
        addDisposeListener(e -> {
            if (image != null && !image.isDisposed()) {
                image.dispose();
            }
            log.trace("ImageRenderer disposed");
        });
    }

    private void paintImage(PaintEvent e) {
        if (image == null || image.isDisposed()) {
            // Draw placeholder
            GC gc = e.gc;
            gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_GRAY));
            gc.drawText("Unable to load image", 10, 10);
            return;
        }

        GC gc = e.gc;
        Rectangle canvasBounds = canvas.getClientArea();

        // Calculate scaled dimensions
        int scaledWidth = (originalWidth * zoomPercent) / 100;
        int scaledHeight = (originalHeight * zoomPercent) / 100;

        // Center image if smaller than canvas
        int x = Math.max(0, (canvasBounds.width - scaledWidth) / 2);
        int y = Math.max(0, (canvasBounds.height - scaledHeight) / 2);

        // Draw scaled image
        gc.drawImage(image, 0, 0, originalWidth, originalHeight, x, y, scaledWidth, scaledHeight);
    }

    private void updateCanvasSize() {
        int scaledWidth = (originalWidth * zoomPercent) / 100;
        int scaledHeight = (originalHeight * zoomPercent) / 100;

        // Ensure minimum size matches scrolled composite
        Rectangle scrolledBounds = scrolled.getClientArea();
        int width = Math.max(scaledWidth, scrolledBounds.width);
        int height = Math.max(scaledHeight, scrolledBounds.height);

        canvas.setSize(width, height);
        scrolled.setMinSize(scaledWidth, scaledHeight);
        canvas.redraw();
    }

    /**
     * Set zoom level (clamped to 25% - 400%).
     */
    public void setZoom(int percent) {
        zoomPercent = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, percent));
        updateCanvasSize();
        log.trace("Zoom set to {}%", zoomPercent);
    }

    /**
     * Get current zoom level.
     */
    public int getZoom() {
        return zoomPercent;
    }

    /**
     * Zoom in by 25%.
     */
    public void zoomIn() {
        setZoom(zoomPercent + ZOOM_STEP);
    }

    /**
     * Zoom out by 25%.
     */
    public void zoomOut() {
        setZoom(zoomPercent - ZOOM_STEP);
    }

    /**
     * Scale image to fit within the panel while maintaining aspect ratio.
     */
    public void fitToWindow() {
        if (originalWidth == 0 || originalHeight == 0) return;

        Rectangle bounds = scrolled.getClientArea();
        if (bounds.width == 0 || bounds.height == 0) return;

        // Calculate zoom to fit
        double widthRatio = (double) bounds.width / originalWidth;
        double heightRatio = (double) bounds.height / originalHeight;
        double ratio = Math.min(widthRatio, heightRatio);

        int fitZoom = (int) (ratio * 100);
        setZoom(fitZoom);
    }

    /**
     * Reset to actual size (100% zoom).
     */
    public void actualSize() {
        setZoom(100);
    }

    /**
     * Get original image dimensions.
     */
    public Point getImageSize() {
        return new Point(originalWidth, originalHeight);
    }
}
