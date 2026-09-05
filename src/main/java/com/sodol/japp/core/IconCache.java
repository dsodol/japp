package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Centralized icon loading and caching.
 * Icons are loaded lazily on first request and cached.
 * Call disposeAll() on application shutdown.
 */
public class IconCache {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected Path wd;
    protected Display display;

    public IconCache(Display display, Path wd) {
        this.display = display;
        this.wd = wd;
    }

    /**
     * Definition for single-image icons (.png, etc.)
     * Supports scaling and background blending.
     */
    public record IconDef(String path, double scale, boolean blendBg) {
        public static IconDef of(String path) {
            return new IconDef(path, 1.0, false);
        }
        public IconDef scale(double s) {
            return new IconDef(path, s, blendBg);
        }
        public IconDef blend() {
            return new IconDef(path, scale, true);
        }
    }

    /**
     * Definition for multi-image icons (.ico files with multiple sizes).
     */
    public record IcoDef(String path) {
        public static IcoDef of(String path) {
            return new IcoDef(path);
        }
    }

    // =========================================================================
    // Icon Definitions
    // =========================================================================

    // Single images
    public static final IconDef FOLDER    = IconDef.of("data/icons/folder.ico");
    public static final IconDef REFRESH   = IconDef.of("data/google_icons/03_view_operations/refresh.png").scale(0.67).blend();
    public static final IconDef STAR      = IconDef.of("data/google_icons/07_favorites_bookmarks/star.png").scale(0.67).blend();
    public static final IconDef KLEOPATRA = IconDef.of("data/google_icons/10_communication/forum.png").scale(0.67).blend();
    public static final IconDef LOCK      = IconDef.of("data/google_icons/06_security/lock.png").scale(0.67).blend();
    public static final IconDef UNLOCK    = IconDef.of("data/google_icons/06_security/unlock.png").scale(0.67).blend();
    public static final IconDef ALERT_RED = IconDef.of("data/google_icons/17_status_alerts/error.png").scale(0.67);
    public static final IconDef SPARK     = IconDef.of("data/icons/claude-spark-32.png").scale(0.5);
    public static final IconDef GPT       = IconDef.of("data/icons/chatgpt-32.png").scale(0.5);
    public static final IconDef TERMINAL  = IconDef.of("data/icons/terminal-32.png").scale(0.5);
    public static final IconDef SETTINGS  = IconDef.of("data/google_icons/05_common_actions/settings.png").scale(0.5);
    public static final IconDef DIFF_VIEWER = IconDef.of("data/google_icons/18_miscellaneous/compare.png").scale(0.5);
    public static final IconDef FOLDER_OPEN = IconDef.of("data/google_icons/01_file_operations/open.png").scale(0.67);
    public static final IconDef CHEVRON_LEFT = IconDef.of("data/google_icons/04_navigation/chevron_left.png").scale(0.67);
    public static final IconDef MD_EDITOR = IconDef.of("data/google_icons/01_file_operations/file.png").scale(0.67);
    public static final IconDef SAVE = IconDef.of("data/google_icons/01_file_operations/save.png").scale(0.67);
    public static final IconDef TEXT_BOLD = IconDef.of("data/google_icons/13_text_formatting/bold.png").scale(0.67).blend();
    public static final IconDef TEXT_ITALIC = IconDef.of("data/google_icons/13_text_formatting/italic.png").scale(0.67).blend();

    // Multi-image (.ico)
    public static final IcoDef APP = IcoDef.of("data/icons/ds_cw.ico");
    public static final IcoDef HEADLESS_RIDER = IcoDef.of("data/icons/HeadlessRider.ico");

    // =========================================================================
    // Caches
    // =========================================================================

    private final Map<IconDef, Image> imageCache = new HashMap<>();
    private final Map<IcoDef, Image[]> icoCache = new HashMap<>();
    private final Map<Object, Map<Integer, Image>> scaledCache = new HashMap<>();

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Get a single image icon. Loads on first access, cached thereafter.
     */
    public Image get(IconDef def) {
        return imageCache.computeIfAbsent(def, this::loadImage);
    }

    /**
     * Get a multi-image icon (.ico). Loads on first access, cached thereafter.
     */
    public Image[] get(IcoDef def) {
        return icoCache.computeIfAbsent(def, this::loadIco);
    }

    /**
     * Get a single-image icon scaled to the specified size.
     * Caches scaled results.
     */
    public Image get(IconDef def, int size) {
        return scaledCache
            .computeIfAbsent(def, k -> new HashMap<>())
            .computeIfAbsent(size, s -> scaleImage(get(def), s));
    }

    /**
     * Get an icon from a multi-image .ico scaled to the specified size.
     * Selects the best source image and scales if needed. Caches scaled results.
     */
    public Image get(IcoDef def, int size) {
        return scaledCache
            .computeIfAbsent(def, k -> new HashMap<>())
            .computeIfAbsent(size, s -> {
                Image best = findBestSource(get(def), s);
                return scaleImage(best, s);
            });
    }

    /**
     * Dispose all cached icons. Call on application shutdown.
     */
    public void disposeAll() {
        for (Image img : imageCache.values()) {
            if (img != null && !img.isDisposed()) {
                img.dispose();
            }
        }
        imageCache.clear();

        for (Image[] imgs : icoCache.values()) {
            if (imgs != null) {
                for (Image img : imgs) {
                    if (img != null && !img.isDisposed()) {
                        img.dispose();
                    }
                }
            }
        }
        icoCache.clear();

        for (Map<Integer, Image> sizeMap : scaledCache.values()) {
            for (Image img : sizeMap.values()) {
                if (img != null && !img.isDisposed()) {
                    img.dispose();
                }
            }
        }
        scaledCache.clear();

        log.debug("All cached icons disposed");
    }

    // =========================================================================
    // Loading
    // =========================================================================

    /**
     * Load application icon.
     * Uses path-based constructor which properly handles .ico files.
     * @return Image or null if not found
     */
    public Image loadIcon(Path iconPath) {
        if (iconPath == null || !Files.exists(iconPath)) {
            log.warn("Icon not found: {}", iconPath);
            return null;
        }

        try {
            log.trace("Reading icon: {}", iconPath);
            return new Image(display, iconPath.toString());
        } catch (Exception e) {
            log.warn("Failed to load icon {}: {}", iconPath, e.getMessage());
            return null;
        }
    }

    /**
     * Load all icon sizes from a .ico file.
     * @return Image[] with all sizes, or null if not found
     */
    public Image[] loadIcons(Display display, Path iconPath) {
        if (iconPath == null || !Files.exists(iconPath)) {
            log.warn("Icon not found: {}", iconPath);
            return null;
        }

        try (InputStream is = Files.newInputStream(iconPath)) {
            log.trace("Reading icons: {}", iconPath);
            ImageLoader loader = new ImageLoader();
            ImageData[] datas = loader.load(is);
            log.debug("Loaded {} icon sizes from {}", datas.length, iconPath);

            Image[] images = new Image[datas.length];
            for (int i = 0; i < datas.length; i++) {
                images[i] = new Image(display, datas[i]);
            }
            return images;
        } catch (Exception e) {
            log.warn("Failed to load icons {}: {}", iconPath, e.getMessage());
            return null;
        }
    }

    private Image loadImage(IconDef def) {
        Path fullPath = wd.resolve(def.path());

        if (def.scale() != 1.0 || def.blendBg()) {
            // Use scaled loading with background blending
            Image img = loadScaledIcon(fullPath, def.scale());
            if (img != null) {
                log.trace("Loaded scaled icon: {} (scale={})", def.path(), def.scale());
            }
            return img;
        } else {
            // Simple load
            Image img = loadIcon(fullPath);
            if (img != null) {
                log.trace("Loaded icon: {}", def.path());
            }
            return img;
        }
    }

    private Image[] loadIco(IcoDef def) {
        Path fullPath = wd.resolve(def.path());
        Image[] imgs = loadIcons(display, fullPath);
        if (imgs != null) {
            log.debug("Loaded ico: {} ({} sizes)", def.path(), imgs.length);
        }
        return imgs;
    }

    // =========================================================================
    // Scaling
    // =========================================================================

    /**
     * Scale an image to the specified size. Returns original if already correct size.
     */
    private Image scaleImage(Image source, int size) {
        if (source == null) return null;
        if (source.getBounds().width == size) return source;

        ImageData data = source.getImageData();
        ImageData scaled = data.scaledTo(size, size);
        return new Image(display, scaled);
    }

    /**
     * Find the best source image for scaling to target size.
     * Prefers smallest larger image (better downscale quality).
     */
    private Image findBestSource(Image[] sources, int targetSize) {
        if (sources == null || sources.length == 0) return null;

        // Exact match first
        for (Image img : sources) {
            if (img.getBounds().width == targetSize) return img;
        }

        // Find smallest larger and largest smaller
        Image larger = null;
        int largerSize = Integer.MAX_VALUE;
        Image smaller = null;
        int smallerSize = 0;

        for (Image img : sources) {
            int w = img.getBounds().width;
            if (w > targetSize && w < largerSize) {
                larger = img;
                largerSize = w;
            }
            if (w < targetSize && w > smallerSize) {
                smaller = img;
                smallerSize = w;
            }
        }

        return larger != null ? larger : smaller;
    }

    /**
     * Load and scale an icon with high quality. Blends with background first, then scales.
     */
    public Image loadScaledIcon(Path path, double scaleFactor) {
        try {
            BufferedImage awtImage = ImageIO.read(path.toFile());
            Color bgColor = display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);

            // Step 1: Blend with background at full resolution
            BufferedImage blended = blendWithBackground(awtImage, bgColor);

            // Step 2: Multi-step downscale for quality
            BufferedImage scaled = multiStepScale(blended, scaleFactor);

            // Step 3: Convert to SWT
            ImageData swtData = convertToSWT(scaled);
            return new Image(display, swtData);
        } catch (IOException e) {
            log.warn("Failed to load icon {}: {}", path, e.getMessage());
            return null;
        }
    }

    /**
     * Blend image alpha with background color, producing an opaque image.
     */
    private BufferedImage blendWithBackground(BufferedImage src, Color bgColor) {
        int w = src.getWidth();
        int h = src.getHeight();
        int bgR = bgColor.getRed();
        int bgG = bgColor.getGreen();
        int bgB = bgColor.getBlue();

        BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = src.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                int red = (argb >> 16) & 0xFF;
                int green = (argb >> 8) & 0xFF;
                int blue = argb & 0xFF;

                double a = alpha / 255.0;
                int finalR = (int) (red * a + bgR * (1 - a));
                int finalG = (int) (green * a + bgG * (1 - a));
                int finalB = (int) (blue * a + bgB * (1 - a));

                result.setRGB(x, y, (finalR << 16) | (finalG << 8) | finalB);
            }
        }
        return result;
    }

    /**
     * Scale image using multi-step approach for better quality.
     */
    private BufferedImage multiStepScale(BufferedImage src, double scaleFactor) {
        int targetW = (int) (src.getWidth() * scaleFactor);
        int targetH = (int) (src.getHeight() * scaleFactor);

        BufferedImage current = src;

        // Progressively halve until within 2x of target
        while (current.getWidth() > targetW * 2) {
            int newW = current.getWidth() / 2;
            int newH = current.getHeight() / 2;
            BufferedImage half = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = half.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(current, 0, 0, newW, newH, null);
            g.dispose();
            current = half;
        }

        // Final scale with bicubic
        BufferedImage result = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(current, 0, 0, targetW, targetH, null);
        g.dispose();

        return result;
    }

    /**
     * Convert AWT BufferedImage (RGB) to SWT ImageData.
     */
    private ImageData convertToSWT(BufferedImage bufferedImage) {
        int width = bufferedImage.getWidth();
        int height = bufferedImage.getHeight();

        ImageData data = new ImageData(width, height, 24,
                new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = bufferedImage.getRGB(x, y);
                data.setPixel(x, y, rgb & 0xFFFFFF);
            }
        }

        return data;
    }

}
