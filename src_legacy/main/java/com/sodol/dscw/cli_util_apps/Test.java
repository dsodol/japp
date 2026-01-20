package com.sodol.dscw.cli_util_apps;

public class Test {
    public static void main(String[] args) {
        ProcessHandle current = ProcessHandle.current();
        ProcessHandle.Info info = current.info();

        System.out.println("PID: " + current.pid());
        System.out.println("command(): " + info.command().orElse("EMPTY"));
        System.out.println("commandLine(): " + info.commandLine().orElse("EMPTY"));
        System.out.println("arguments(): " + (info.arguments().isPresent()
            ? String.join(" ", info.arguments().get()) : "EMPTY"));
        System.out.println();
        System.out.println("sun.java.command: " + System.getProperty("sun.java.command"));
    }
}
