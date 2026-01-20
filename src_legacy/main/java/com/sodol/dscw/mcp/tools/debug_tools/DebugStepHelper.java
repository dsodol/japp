package com.sodol.dscw.mcp.tools.debug_tools;

import com.sodol.dscw.mcp.tools.ToolResult;
import com.sun.jdi.event.LocatableEvent;
import com.sun.jdi.request.StepRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.TimeUnit;

/**
 * Shared stepping logic for step_over, step_into, step_out tools.
 */
class DebugStepHelper {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    static ToolResult step(int depth, Runnable onSuccess) {
        log.trace("debugStep: depth={}", depth);
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (!session.isSuspended() || session.getCurrentThread() == null) {
            return ToolResult.error("Not suspended at a specific location. Use debug_suspend or hit a breakpoint first.");
        }

        long startNanos = System.nanoTime();
        try {
            StepRequest stepRequest = session.getVm().eventRequestManager().createStepRequest(
                session.getCurrentThread(), StepRequest.STEP_LINE, depth);
            stepRequest.addCountFilter(1);
            stepRequest.enable();

            session.getStoppedEvents().clear();
            session.getVm().resume();
            session.setSuspended(false);

            LocatableEvent event = session.getStoppedEvents().poll(10, TimeUnit.SECONDS);
            long elapsedNanos = System.nanoTime() - startNanos;

            if (event == null) {
                session.getVm().suspend();
                session.setSuspended(true);
                session.setCurrentThread(session.findMainThread());
                return ToolResult.success(String.format("Step timeout - manually suspended. Elapsed: %,d ns\nCurrent location:\n%s",
                    elapsedNanos, session.formatStoppedState()));
            }

            session.setSuspended(true);
            session.setCurrentThread(event.thread());
            session.setCurrentFrameIndex(0);

            if (onSuccess != null) onSuccess.run();
            return ToolResult.success(String.format("Elapsed: %,d ns\n%s", elapsedNanos, session.formatStoppedState()));

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolResult.error("Interrupted during step.");
        } catch (Exception e) {
            log.error("debugStep error: {}", e.getMessage(), e);
            return ToolResult.error("Error stepping: " + e.getMessage());
        }
    }
}
