package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.io.IOException;
import java.lang.invoke.MethodHandles;

/**
 * Mouse input and coordinate helpers for Debug API.
 * Provides cursor position, DPI conversion, and mouse animation.
 */
public class MouseHelpers {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static Robot robot;

    /**
     * Lazy-initialize Robot.
     */
    public static Robot getRobot() {
        if (robot == null) {
            try {
                robot = new Robot();
                robot.setAutoDelay(10);
                log.debug("Robot initialized");
            } catch (java.awt.AWTException e) {
                log.warn("Failed to initialize Robot: {}", e.getMessage());
            }
        }
        return robot;
    }

    /**
     * Get Robot instance, send 500 if unavailable.
     * @return Robot or null if error sent
     */
    public static Robot requireRobot(HttpExchange exchange) throws IOException {
        Robot r = getRobot();
        if (r == null) {
            HttpHelpers.sendResponse(exchange, 500, HttpHelpers.errorResponse("Robot not available"));
        }
        return r;
    }

    /**
     * Convert physical screen coordinates to logical (for Robot).
     */
    public static int[] toLogical(App app, int physicalX, int physicalY) {
        return new int[] {
            (int) (physicalX / app.getDpiScaleX()),
            (int) (physicalY / app.getDpiScaleY())
        };
    }

    /**
     * Convert logical screen coordinates to physical.
     */
    public static int[] toPhysical(App app, int logicalX, int logicalY) {
        return new int[] {
            (int) (logicalX * app.getDpiScaleX()),
            (int) (logicalY * app.getDpiScaleY())
        };
    }

    /**
     * Normalize a Point from SWT logical coordinates to Debug API standard (physical pixels).
     */
    public static Point normalize(App app, Point logical) {
        return new Point(
            (int) (logical.x * app.getDpiScaleX()),
            (int) (logical.y * app.getDpiScaleY())
        );
    }

    /**
     * Normalize a Rectangle from SWT logical coordinates to Debug API standard (physical pixels).
     */
    public static Rectangle normalize(App app, Rectangle logical) {
        return new Rectangle(
            (int) (logical.x * app.getDpiScaleX()),
            (int) (logical.y * app.getDpiScaleY()),
            (int) (logical.width * app.getDpiScaleX()),
            (int) (logical.height * app.getDpiScaleY())
        );
    }

    /**
     * Normalize bounds from position and size to Debug API standard (physical pixels).
     * Convenience method for common pattern: screenPos from toDisplay() + bounds from getBounds().
     */
    public static Rectangle normalize(App app, Point screenPos, Rectangle bounds) {
        return new Rectangle(
            (int) (screenPos.x * app.getDpiScaleX()),
            (int) (screenPos.y * app.getDpiScaleY()),
            (int) (bounds.width * app.getDpiScaleX()),
            (int) (bounds.height * app.getDpiScaleY())
        );
    }

    /**
     * Animate mouse from current position to target over 500ms.
     * Accepts physical screen pixels, converts to logical for Robot.
     * @param app App instance for DPI scaling
     * @param robot Robot instance
     * @param physicalTargetX target X in physical pixels
     * @param physicalTargetY target Y in physical pixels
     */
    public static void animateTo(App app, Robot robot, int physicalTargetX, int physicalTargetY) throws InterruptedException {
        int[] start = com.sodol.infra.windows.User32.GetPhysicalCursorPos();
        if (start == null) {
            // Fallback: just move directly (convert to logical)
            int[] logical = toLogical(app, physicalTargetX, physicalTargetY);
            robot.mouseMove(logical[0], logical[1]);
            return;
        }

        int startX = start[0];
        int startY = start[1];

        int steps = 50;
        int sleepMs = 10;  // 500ms total

        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            // Interpolate in physical space
            int physX = (int) (startX + t * (physicalTargetX - startX));
            int physY = (int) (startY + t * (physicalTargetY - startY));
            // Convert to logical for Robot
            int[] logical = toLogical(app, physX, physY);
            robot.mouseMove(logical[0], logical[1]);
            Thread.sleep(sleepMs);
        }

        // Ensure exact final position (convert to  logical)
        int[] logicalTarget = toLogical(app, physicalTargetX, physicalTargetY);
        robot.mouseMove(logicalTarget[0], logicalTarget[1]);
    }

    /**
     * Animate mouse in an L-shape: first vertically to target Y, then horizontally to target X.
     * Used for menu navigation to avoid crossing adjacent menu bar items.
     */
    public static void animateLShape(App app, Robot robot, int physicalTargetX, int physicalTargetY) throws InterruptedException {
        int[] start = com.sodol.infra.windows.User32.GetPhysicalCursorPos();
        if (start == null) {
            int[] logical = toLogical(app, physicalTargetX, physicalTargetY);
            robot.mouseMove(logical[0], logical[1]);
            return;
        }

        int startX = start[0];
        int startY = start[1];

        int stepsPerLeg = 25;
        int sleepMs = 10;  // 250ms per leg, 500ms total

        // Leg 1: move vertically (keep startX, interpolate Y)
        for (int i = 1; i <= stepsPerLeg; i++) {
            double t = (double) i / stepsPerLeg;
            int physY = (int) (startY + t * (physicalTargetY - startY));
            int[] logical = toLogical(app, startX, physY);
            robot.mouseMove(logical[0], logical[1]);
            Thread.sleep(sleepMs);
        }

        // Leg 2: move horizontally (keep targetY, interpolate X)
        for (int i = 1; i <= stepsPerLeg; i++) {
            double t = (double) i / stepsPerLeg;
            int physX = (int) (startX + t * (physicalTargetX - startX));
            int[] logical = toLogical(app, physX, physicalTargetY);
            robot.mouseMove(logical[0], logical[1]);
            Thread.sleep(sleepMs);
        }

        // Ensure exact final position
        int[] logicalTarget = toLogical(app, physicalTargetX, physicalTargetY);
        robot.mouseMove(logicalTarget[0], logicalTarget[1]);
    }
}
