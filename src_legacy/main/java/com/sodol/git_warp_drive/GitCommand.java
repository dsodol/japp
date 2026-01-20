package com.sodol.git_warp_drive;

import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

/**
 * Accumulates git command arguments.
 */
public final class GitCommand {
    
    private String subcommand;
    private final List<String> globalOptions = new ArrayList<>();
    private final List<String> options = new ArrayList<>();
    private final List<String> arguments = new ArrayList<>();
    private final Map<String, String> environmentVariables = new HashMap<>();
    private Path workingDirectory;
    private Duration timeout;
    
    public GitCommand(String subcommand) {
        this.subcommand = Objects.requireNonNull(subcommand);
    }
    
    public GitCommand addGlobalOption(String... parts) {
        globalOptions.addAll(Arrays.asList(parts));
        return this;
    }
    
    public GitCommand addOption(String option) {
        options.add(option);
        return this;
    }
    
    public GitCommand addOption(String option, String value) {
        options.add(option);
        options.add(value);
        return this;
    }
    
    public GitCommand addOptionWithEquals(String option, String value) {
        options.add(option + "=" + value);
        return this;
    }
    
    public GitCommand addArgument(String arg) {
        arguments.add(arg);
        return this;
    }
    
    public GitCommand workingDirectory(Path dir) {
        this.workingDirectory = dir;
        return this;
    }
    
    public GitCommand timeout(Duration timeout) {
        this.timeout = timeout;
        return this;
    }
    
    /**
     * Set an environment variable for this command.
     * 
     * <p><strong>Security Warning:</strong> Environment variables are passed directly to git.
     * Never pass untrusted input. Malicious values for variables like {@code GIT_SSH_COMMAND},
     * {@code GIT_EXTERNAL_DIFF}, or {@code GIT_ASKPASS} can result in arbitrary code execution.
     * 
     * @param key the environment variable name
     * @param value the environment variable value
     * @return this command for chaining
     */
    public GitCommand environmentVariable(String key, String value) {
        this.environmentVariables.put(key, value);
        return this;
    }
    
    public Path workingDirectory() { return workingDirectory; }
    public Duration timeout() { return timeout; }
    public Map<String, String> environmentVariables() { 
        return Collections.unmodifiableMap(environmentVariables); 
    }
    
    public List<String> toCommandList(String gitExecutable) {
        List<String> result = new ArrayList<>();
        result.add(gitExecutable);
        result.addAll(globalOptions);
        for (String part : subcommand.split("\\s+")) {
            result.add(part);
        }
        result.addAll(options);
        result.addAll(arguments);
        return result;
    }
    
    public String toCommandString() {
        return String.join(" ", toCommandList("git"));
    }
    
    @Override
    public String toString() {
        return toCommandString();
    }
}
