package com.sodol.infra;

import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Utility class for image operations.
 */
public class ImageUtils {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Load an image and scale it to the specified size.
     * @param display The display
     * @param path Path to the image file
     * @param size Target size (width and height, square)
     * @return Scaled image, or null if loading failed. Caller must dispose.
     */
    public static Image loadScaled(Display display, String path, int size) {
        return loadScaled(display, path, size, size);
    }

    /**
     * Load an image and scale it to the specified dimensions.
     * @param display The display
     * @param path Path to the image file
     * @param width Target width
     * @param height Target height
     * @return Scaled image, or null if loading failed. Caller must dispose.
     */
    public static Image loadScaled(Display display, String path, int width, int height) {
        try {
            log.trace("Loading image: {} (scaling to {}x{})", path, width, height);
            ImageData data = new ImageData(path);
            ImageData scaled = data.scaledTo(width, height);
            return new Image(display, scaled);
        } catch (Exception e) {
            log.warn("Failed to load image {}: {}", path, e.getMessage());
            return null;
        }
    }

    /**
     * Calculate icon size proportional to font height.
     * @param fontHeight The font height in pixels
     * @return Recommended icon size
     */
    public static int getIconSize(int fontHeight) {
        return fontHeight + 4;
    }
}
