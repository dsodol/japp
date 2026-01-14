package com.sodol.infra;

public class ParentProcessTree {

    public static String getProcessTree() {
        java.util.List<ProcessHandle> chain = new java.util.ArrayList<>();
        ProcessHandle proc = ProcessHandle.current();
        long currentPid = proc.pid();
        chain.add(proc);
        while (proc.parent().isPresent()) {
            proc = proc.parent().get();
            chain.add(proc);
        }

        StringBuilder result = new StringBuilder();
        result.append("Process tree:\n");
        for (int i = chain.size() - 1; i >= 0; i--) {
            ProcessHandle p = chain.get(i);
            ProcessHandle.Info info = p.info();

            int depth = chain.size() - 1 - i;
            String indent = "  ".repeat(depth);

            String exe = info.command()
                    .map(c -> {
                        int lastSlash = Math.max(c.lastIndexOf('/'), c.lastIndexOf('\\'));
                        return lastSlash >= 0 ? c.substring(lastSlash + 1) : c;
                    })
                    .orElse("?");

            String cmdLine;
            if (p.pid() == currentPid) {
                StringBuilder sb = new StringBuilder();
                sb.append(info.command().orElse("java"));
                java.lang.management.RuntimeMXBean runtime = java.lang.management.ManagementFactory.getRuntimeMXBean();
                for (String arg : runtime.getInputArguments()) {
                    sb.append(" ").append(arg);
                }
                String javaCmd = System.getProperty("sun.java.command", "");
                if (!javaCmd.isEmpty()) {
                    sb.append(" ").append(javaCmd);
                }
                cmdLine = sb.toString();
            } else {
                String winCmdLine = com.sodol.infra.windows.ProcessUtils.getCommandLine(p.pid());
                cmdLine = (winCmdLine != null) ? winCmdLine : exe;
            }

            result.append(indent).append("[").append(p.pid()).append("] ").append(cmdLine).append("\n");
        }
        return result.toString();
    }

}
