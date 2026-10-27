package com.sodol.japp.ui.browser;

import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Colours and icons of the browser UI, after Chrome's light theme. Icons are the 32 px Material
 * Symbols in data/google_icons, tinted and scaled with their transparency kept (IconCache blends
 * scaled icons onto the widget background, which shows as a box on a hover highlight).
 * Sizes are logical pixels; {@link #px} applies the screen's DPI scale, which SWT does not.
 */
public final class BrowserTheme {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final Color TOOLBAR = new Color(255, 255, 255);
    public static final Color ADDRESS_FIELD = new Color(241, 243, 244);
    public static final Color ADDRESS_FIELD_HOVER = new Color(232, 234, 237);
    public static final Color FOCUS_RING = new Color(26, 115, 232);
    public static final Color HOVER = new Color(235, 236, 237);
    public static final Color PRESSED = new Color(222, 224, 226);
    public static final Color SEPARATOR = new Color(218, 220, 224);
    public static final Color TEXT = new Color(32, 33, 36);
    public static final Color SECONDARY_TEXT = new Color(95, 99, 104);
    public static final Color LOADING = new Color(26, 115, 232);
    /** The tint of every toolbar icon. */
    public static final int ICON_RGB = 0x5F6368;

    public static final String BACK = "04_navigation/back.png";
    public static final String FORWARD = "04_navigation/forward.png";
    public static final String RELOAD = "03_view_operations/refresh.png";
    public static final String STOP = "01_file_operations/close.png";
    public static final String CLOSE = "01_file_operations/close.png";
    public static final String MENU = "09_window_controls/more_vert.png";
    public static final String LOCK = "06_security/lock.png";
    public static final String INFO = "05_common_actions/info.png";
    public static final String STAR = "07_favorites_bookmarks/star.png";
    public static final String STAR_OUTLINE = "07_favorites_bookmarks/star_outline.png";
    public static final String GLOBE = "16_interface_theme/language.png";
    public static final String EXTENSION = "18_miscellaneous/extension.png";
    public static final String DOWNLOAD = "05_common_actions/download.png";
    public static final String MESSAGE_INFO = "17_status_alerts/info_alert.png";
    public static final String MESSAGE_SUCCESS = "17_status_alerts/success.png";
    public static final String MESSAGE_WARNING = "17_status_alerts/warning.png";
    public static final String MESSAGE_ERROR = "17_status_alerts/error.png";

    /** Logical sizes. */
    public static final int ICON = 16;
    public static final int BUTTON = 28;

    private static final Map<String, Image> ICONS = new HashMap<>();
    private static double dpiScale = 1.0;
    private static Path iconRoot;

    private BrowserTheme() {}

    /** Once per application, before the first icon: where data/google_icons is and the DPI scale. */
    public static synchronized void init(Display display, Path workingDirectory, double scale) {
        if (iconRoot != null) return;
        iconRoot = workingDirectory.resolve("data/google_icons");
        dpiScale = scale;
        display.disposeExec(BrowserTheme::disposeIcons);
    }

    /** Logical pixels to screen pixels. */
    public static int px(int logical) {
        return (int) Math.round(logical * dpiScale);
    }

    /** An icon tinted with {@code rgb}, {@code logicalSize} logical pixels square; cached, disposed with the display. */
    public static synchronized Image icon(Display display, String name, int logicalSize, int rgb) {
        int size = px(logicalSize);
        return ICONS.computeIfAbsent(name + "@" + size + "#" + Integer.toHexString(rgb), key -> {
            Path file = iconRoot.resolve(name);
            log.trace("Reading icon {}", file);
            try {
                BufferedImage source = ImageIO.read(file.toFile());
                if (source == null) throw new IOException("Not an image: " + file);
                return new Image(display, toImageData(scale(source, size), rgb));
            } catch (IOException e) {
                log.warn("Cannot load browser icon {}: {}", file, e.getMessage());
                return new Image(display, size, size);
            }
        });
    }

    /** The usual toolbar icon: 16 logical pixels, grey. */
    public static Image icon(Display display, String name) {
        return icon(display, name, ICON, ICON_RGB);
    }

    /**
     * A PNG (e.g. a favicon) as an image {@code logicalSize} logical pixels square, transparency kept.
     * The caller disposes it. Null when the bytes are not an image.
     */
    public static Image fromPng(Display display, byte[] png, int logicalSize) {
        try {
            BufferedImage source = ImageIO.read(new ByteArrayInputStream(png));
            if (source == null) return null;
            return new Image(display, toImageData(scale(source, px(logicalSize)), -1));
        } catch (IOException e) {
            log.warn("Cannot decode an image of {} bytes: {}", png.length, e.getMessage());
            return null;
        }
    }

    /** Halves while more than twice too big, then one bicubic step: keeps thin icon strokes readable. */
    private static BufferedImage scale(BufferedImage source, int size) {
        BufferedImage current = toArgb(source);
        while (current.getWidth() >= size * 2) {
            current = draw(current, current.getWidth() / 2, current.getHeight() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        return current.getWidth() == size ? current : draw(current, size, size, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    }

    private static BufferedImage toArgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_ARGB) return source;
        return draw(source, source.getWidth(), source.getHeight(), RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    private static BufferedImage draw(BufferedImage source, int width, int height, Object interpolation) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, width, height, null);
        g.dispose();
        return result;
    }

    /** ARGB to SWT image data with an alpha channel; {@code rgb} >= 0 replaces every pixel's colour, keeping its alpha. */
    private static ImageData toImageData(BufferedImage image, int rgb) {
        int width = image.getWidth();
        int height = image.getHeight();
        ImageData data = new ImageData(width, height, 24, new PaletteData(0xFF0000, 0x00FF00, 0x0000FF));
        byte[] alpha = new byte[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = image.getRGB(x, y);
                data.setPixel(x, y, rgb >= 0 ? rgb : argb & 0xFFFFFF);
                alpha[y * width + x] = (byte) (argb >>> 24);
            }
        }
        data.alphaData = alpha;
        return data;
    }

    private static synchronized void disposeIcons() {
        for (Image image : ICONS.values()) image.dispose();
        ICONS.clear();
    }
}
