package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.jdi.*;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;
import com.sun.jdi.event.*;
import com.sun.jdi.request.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Shared state and helper methods for debug tools.
 * 
 * <p>This singleton holds the JDI connection state, breakpoints,
 * event handling, and utility methods used by all debug tools.
 */
public class DebugSession {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Path DEBUG_SETTINGS_FILE = Path.of("data/debug_settings.json");
    private static final int DEFAULT_DEBUG_PORT = 5005;

    // === Singleton ===
    private static final DebugSession INSTANCE = new DebugSession();

    public static DebugSession getInstance() {
        return INSTANCE;
    }

    private DebugSession() {}

    // === Connection State ===
    private VirtualMachine vm = null;
    private boolean connected = false;
    private int connectedPort = 0;

    // === Execution Context ===
    private ThreadReference currentThread = null;
    private int currentFrameIndex = 0;
    private volatile String stopReason = null;
    private volatile boolean isSuspended = false;

    // === Breakpoints ===
    private final Map<String, BreakpointRequest> breakpoints = new LinkedHashMap<>();
    private int breakpointIdCounter = 0;

    // === Deferred Breakpoints ===
    private final Map<String, DeferredBreakpoint> deferredBreakpoints = new LinkedHashMap<>();
    private final Map<ClassPrepareRequest, String> classPrepareRequests = new HashMap<>();

    public record DeferredBreakpoint(String className, int line, String methodName, String location) {}

    // === Event Handling ===
    private Thread eventThread = null;
    private final BlockingQueue<LocatableEvent> stoppedEvents = new ArrayBlockingQueue<>(1);

    // === Getters ===
    public VirtualMachine getVm() { return vm; }
    public boolean isConnected() { return connected; }
    public int getConnectedPort() { return connectedPort; }
    public ThreadReference getCurrentThread() { return currentThread; }
    public int getCurrentFrameIndex() { return currentFrameIndex; }
    public String getStopReason() { return stopReason; }
    public boolean isSuspended() { return isSuspended; }
    public Map<String, BreakpointRequest> getBreakpoints() { return breakpoints; }
    public Map<String, DeferredBreakpoint> getDeferredBreakpoints() { return deferredBreakpoints; }
    public BlockingQueue<LocatableEvent> getStoppedEvents() { return stoppedEvents; }

    // === Setters ===
    public void setCurrentThread(ThreadReference thread) { this.currentThread = thread; }
    public void setCurrentFrameIndex(int index) { this.currentFrameIndex = index; }
    public void setStopReason(String reason) { this.stopReason = reason; }
    public void setSuspended(boolean suspended) { this.isSuspended = suspended; }

    // === Connection Management ===

    public VirtualMachine connect(int port) throws Exception {
        AttachingConnector connector = Bootstrap.virtualMachineManager()
            .attachingConnectors()
            .stream()
            .filter(c -> c.name().equals("com.sun.jdi.SocketAttach"))
            .findFirst()
            .orElseThrow(() -> new Exception("SocketAttach connector not found"));

        Map<String, Connector.Argument> args = connector.defaultArguments();
        args.get("hostname").setValue("localhost");
        args.get("port").setValue(String.valueOf(port));

        log.info("Connecting to localhost:{}", port);
        vm = connector.attach(args);
        connected = true;
        connectedPort = port;
        isSuspended = false;
        currentThread = null;
        currentFrameIndex = 0;
        stopReason = null;

        startEventThread();
        return vm;
    }

    public void cleanup() {
        connected = false;
        isSuspended = false;
        currentThread = null;
        currentFrameIndex = 0;
        stopReason = null;
        connectedPort = 0;

        if (eventThread != null) {
            eventThread.interrupt();
            eventThread = null;
        }

        if (vm != null) {
            try {
                vm.dispose();
            } catch (Exception ignored) {
            }
            vm = null;
        }

        stoppedEvents.clear();
    }

    public void clearBreakpoints() {
        breakpoints.clear();
        deferredBreakpoints.clear();
        classPrepareRequests.clear();
        breakpointIdCounter = 0;
    }

    public String nextBreakpointId() {
        return "bp" + (++breakpointIdCounter);
    }

    // === Event Thread ===

    private void startEventThread() {
        eventThread = new Thread(() -> {
            log.debug("Event thread started");
            try {
                while (connected && vm != null) {
                    EventSet events = vm.eventQueue().remove();
                    for (Event event : events) {
                        handleEvent(event, events);
                    }
                }
            } catch (InterruptedException e) {
                log.debug("Event thread interrupted");
            } catch (VMDisconnectedException e) {
                log.debug("VM disconnected");
                cleanup();
            } catch (Exception e) {
                log.error("Event thread error: {}", e.getMessage(), e);
            }
            log.debug("Event thread exiting");
        }, "JDI-Events");
        eventThread.start();
    }

    private void handleEvent(Event event, EventSet eventSet) {
        if (event instanceof BreakpointEvent bp) {
            log.debug("Breakpoint hit at {}", bp.location());
            currentThread = bp.thread();
            currentFrameIndex = 0;
            stopReason = "breakpoint at " + formatLocation(bp.location());
            isSuspended = true;
            stoppedEvents.offer(bp);

        } else if (event instanceof StepEvent step) {
            log.debug("Step completed at {}", step.location());
            step.request().disable();
            vm.eventRequestManager().deleteEventRequest(step.request());

            currentThread = step.thread();
            currentFrameIndex = 0;
            stopReason = "step to " + formatLocation(step.location());
            isSuspended = true;
            stoppedEvents.offer(step);

        } else if (event instanceof VMDeathEvent || event instanceof VMDisconnectEvent) {
            log.info("VM terminated");
            cleanup();

        } else if (event instanceof VMStartEvent) {
            log.debug("VM start event - staying suspended for user control");
            isSuspended = true;
            currentThread = findMainThread();
            stopReason = "VM started (suspended)";

        } else if (event instanceof ClassPrepareEvent cpe) {
            handleClassPrepare(cpe);
            eventSet.resume();

        } else {
            eventSet.resume();
        }
    }

    private void handleClassPrepare(ClassPrepareEvent event) {
        ReferenceType type = event.referenceType();
        String typeName = type.name();
        log.debug("Class prepared: {}", typeName);

        List<String> toActivate = new ArrayList<>();
        for (var entry : deferredBreakpoints.entrySet()) {
            String bpId = entry.getKey();
            DeferredBreakpoint deferred = entry.getValue();

            if (typeName.equals(deferred.className()) || typeName.endsWith("." + deferred.className())) {
                try {
                    Location loc = null;
                    if (deferred.line() > 0) {
                        List<Location> locations = type.locationsOfLine(deferred.line());
                        if (!locations.isEmpty()) {
                            loc = locations.get(0);
                        }
                    } else if (deferred.methodName() != null) {
                        List<Method> methods = type.methodsByName(deferred.methodName());
                        if (!methods.isEmpty()) {
                            loc = methods.get(0).location();
                        }
                    }

                    if (loc != null) {
                        BreakpointRequest bp = vm.eventRequestManager().createBreakpointRequest(loc);
                        bp.enable();
                        breakpoints.put(bpId, bp);
                        toActivate.add(bpId);
                        log.info("Breakpoint {} activated at {}", bpId, formatLocation(loc));
                    } else {
                        log.warn("Could not resolve deferred breakpoint {} in class {}", bpId, typeName);
                    }
                } catch (AbsentInformationException e) {
                    log.warn("No debug info for class {}: {}", typeName, e.getMessage());
                }
            }
        }

        for (String bpId : toActivate) {
            deferredBreakpoints.remove(bpId);
        }

        classPrepareRequests.entrySet().removeIf(entry -> {
            if (toActivate.contains(entry.getValue())) {
                entry.getKey().disable();
                vm.eventRequestManager().deleteEventRequest(entry.getKey());
                return true;
            }
            return false;
        });
    }

    // === Thread Helpers ===

    public ThreadReference findMainThread() {
        if (vm == null) return null;

        for (ThreadReference thread : vm.allThreads()) {
            if ("main".equals(thread.name())) {
                return thread;
            }
        }
        List<ThreadReference> threads = vm.allThreads();
        return threads.isEmpty() ? null : threads.get(0);
    }

    public void appendThreadInfo(StringBuilder sb, ThreadReference thread) {
        try {
            String status = switch (thread.status()) {
                case ThreadReference.THREAD_STATUS_RUNNING -> "RUNNING";
                case ThreadReference.THREAD_STATUS_SLEEPING -> "SLEEPING";
                case ThreadReference.THREAD_STATUS_WAIT -> "WAITING";
                case ThreadReference.THREAD_STATUS_MONITOR -> "BLOCKED";
                case ThreadReference.THREAD_STATUS_NOT_STARTED -> "NOT_STARTED";
                case ThreadReference.THREAD_STATUS_ZOMBIE -> "ZOMBIE";
                default -> "STATUS=" + thread.status();
            };

            sb.append("Thread: ").append(thread.name()).append(" [").append(status).append("]");
            if (thread == currentThread) {
                sb.append(" <-- current");
            }
            sb.append("\n");

            if (isSuspended) {
                try {
                    List<StackFrame> frames = thread.frames();
                    int limit = Math.min(frames.size(), 5);
                    for (int i = 0; i < limit; i++) {
                        sb.append("    at ").append(formatLocation(frames.get(i).location())).append("\n");
                    }
                    if (frames.size() > limit) {
                        sb.append("    ... ").append(frames.size() - limit).append(" more\n");
                    }
                } catch (IncompatibleThreadStateException e) {
                    sb.append("    (cannot get stack)\n");
                }
            }
            sb.append("\n");

        } catch (Exception e) {
            sb.append("Thread: ").append(thread.name()).append(" (error: ").append(e.getMessage()).append(")\n\n");
        }
    }

    // === Location Parsing ===

    public Location parseLocation(String location) throws Exception {
        if (location.contains(":")) {
            String[] parts = location.split(":");
            String className = parts[0];
            int line = Integer.parseInt(parts[1]);
            return findLocationByLine(className, line);
        }

        if (location.contains(".")) {
            int lastDot = location.lastIndexOf('.');
            String className = location.substring(0, lastDot);
            String methodName = location.substring(lastDot + 1);
            return findLocationByMethod(className, methodName);
        }

        throw new Exception("Invalid location format. Use 'ClassName:line' or 'ClassName.methodName'");
    }

    private Location findLocationByLine(String className, int line) throws Exception {
        for (ReferenceType type : vm.allClasses()) {
            String typeName = type.name();
            if (typeName.equals(className) || typeName.endsWith("." + className)) {
                try {
                    List<Location> locations = type.locationsOfLine(line);
                    if (!locations.isEmpty()) {
                        return locations.get(0);
                    }
                } catch (AbsentInformationException ignored) {
                }
            }
        }
        return null;
    }

    private Location findLocationByMethod(String className, String methodName) throws Exception {
        for (ReferenceType type : vm.allClasses()) {
            String typeName = type.name();
            if (typeName.equals(className) || typeName.endsWith("." + className)) {
                List<Method> methods = type.methodsByName(methodName);
                if (!methods.isEmpty()) {
                    Location loc = methods.get(0).location();
                    if (loc != null) {
                        return loc;
                    }
                }
            }
        }
        return null;
    }

    public void addDeferredBreakpoint(String id, String location) {
        String className;
        int line = -1;
        String methodName = null;

        if (location.contains(":")) {
            String[] parts = location.split(":");
            className = parts[0];
            line = Integer.parseInt(parts[1]);
        } else {
            int lastDot = location.lastIndexOf('.');
            className = location.substring(0, lastDot);
            methodName = location.substring(lastDot + 1);
        }

        DeferredBreakpoint deferred = new DeferredBreakpoint(className, line, methodName, location);
        deferredBreakpoints.put(id, deferred);

        ClassPrepareRequest cpr = vm.eventRequestManager().createClassPrepareRequest();
        cpr.addClassFilter("*" + className);
        cpr.enable();
        classPrepareRequests.put(cpr, id);

        log.debug("Deferred breakpoint {} for class {} (line={}, method={})", id, className, line, methodName);
    }

    public Map<ClassPrepareRequest, String> getClassPrepareRequests() {
        return classPrepareRequests;
    }

    // === Formatting ===

    public String formatLocation(Location loc) {
        try {
            return loc.declaringType().name() + "." + loc.method().name() +
                   "(" + loc.sourceName() + ":" + loc.lineNumber() + ")";
        } catch (Exception e) {
            return loc.toString();
        }
    }

    public String formatValue(Value value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof StringReference str) {
            String s = str.value();
            if (s.length() > 50) {
                s = s.substring(0, 47) + "...";
            }
            return "\"" + s + "\"";
        }
        if (value instanceof PrimitiveValue) {
            return value.toString();
        }
        if (value instanceof ObjectReference obj) {
            return obj.type().name() + "@" + Long.toHexString(obj.uniqueID());
        }
        return value.toString();
    }

    public String formatStoppedState() {
        StringBuilder sb = new StringBuilder();
        sb.append("Stopped: ").append(stopReason).append("\n");
        sb.append("Thread: ").append(currentThread != null ? currentThread.name() : "(none)").append("\n\n");

        if (currentThread != null) {
            try {
                sb.append("Stack:\n");
                List<StackFrame> frames = currentThread.frames();
                int limit = Math.min(frames.size(), 10);
                for (int i = 0; i < limit; i++) {
                    String marker = (i == currentFrameIndex) ? " -> " : "    ";
                    sb.append(marker).append("#").append(i).append("  ")
                      .append(formatLocation(frames.get(i).location())).append("\n");
                }
                if (frames.size() > limit) {
                    sb.append("    ... ").append(frames.size() - limit).append(" more frames\n");
                }
            } catch (Exception e) {
                sb.append("  (error getting stack: ").append(e.getMessage()).append(")\n");
            }
        }

        return sb.toString();
    }

    // === Expression Evaluation ===

    public Value evaluateExpression(StackFrame frame, String expr) throws Exception {
        expr = expr.trim();

        String[] parts = splitExpression(expr);
        if (parts.length == 0) {
            throw new Exception("Empty expression");
        }

        Value current = resolveVariable(frame, parts[0]);

        for (int i = 1; i < parts.length; i++) {
            if (current == null) {
                throw new Exception("Null reference at '" + parts[i-1] + "'");
            }
            if (!(current instanceof ObjectReference obj)) {
                throw new Exception("Cannot access member on primitive type");
            }

            String part = parts[i];
            if (part.endsWith("()")) {
                String methodName = part.substring(0, part.length() - 2);
                current = invokeMethod(obj, methodName);
            } else {
                current = getField(obj, part);
            }
        }

        return current;
    }

    private String[] splitExpression(String expr) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int parenDepth = 0;

        for (char c : expr.toCharArray()) {
            if (c == '(') parenDepth++;
            if (c == ')') parenDepth--;

            if (c == '.' && parenDepth == 0) {
                if (!current.isEmpty()) {
                    parts.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }

        return parts.toArray(new String[0]);
    }

    private Value resolveVariable(StackFrame frame, String name) throws Exception {
        if ("this".equals(name)) {
            return frame.thisObject();
        }

        try {
            LocalVariable var = frame.visibleVariableByName(name);
            if (var != null) {
                return frame.getValue(var);
            }
        } catch (AbsentInformationException ignored) {
        }

        ObjectReference thisObj = frame.thisObject();
        if (thisObj != null) {
            ReferenceType type = thisObj.referenceType();
            Field field = type.fieldByName(name);
            if (field != null) {
                return thisObj.getValue(field);
            }
        }

        ReferenceType declaringType = frame.location().declaringType();
        Field field = declaringType.fieldByName(name);
        if (field != null && field.isStatic()) {
            return declaringType.getValue(field);
        }

        throw new Exception("Cannot resolve: " + name);
    }

    private Value getField(ObjectReference obj, String fieldName) throws Exception {
        ReferenceType type = obj.referenceType();
        Field field = type.fieldByName(fieldName);
        if (field == null) {
            throw new Exception("No field '" + fieldName + "' in " + type.name());
        }
        return obj.getValue(field);
    }

    private Value invokeMethod(ObjectReference obj, String methodName) throws Exception {
        ReferenceType type = obj.referenceType();
        List<Method> methods = type.methodsByName(methodName);

        Method method = null;
        for (Method m : methods) {
            if (m.argumentTypes().isEmpty()) {
                method = m;
                break;
            }
        }

        if (method == null) {
            throw new Exception("No no-arg method '" + methodName + "' in " + type.name());
        }

        return obj.invokeMethod(currentThread, method, List.of(), ObjectReference.INVOKE_SINGLE_THREADED);
    }

    // === Settings ===

    public int readDebugPort() throws Exception {
        if (Files.exists(DEBUG_SETTINGS_FILE)) {
            JsonNode root = JSON.readTree(DEBUG_SETTINGS_FILE.toFile());
            JsonNode portNode = root.get("javaDebugPort");
            if (portNode != null && portNode.isNumber()) {
                return portNode.asInt();
            }
        }
        return DEFAULT_DEBUG_PORT;
    }
}
