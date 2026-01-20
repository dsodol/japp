package com.sodol.git_warp_drive;

import com.sodol.git_warp_drive.command.GitCommand;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Policy for controlling which git commands are allowed to execute.
 *
 * <p>Use the builder to define allowed commands:
 * <pre>{@code
 * CommandPolicy policy = CommandPolicy.builder()
 *     .denyByDefault()
 *     .allow(StatusCommand.class)
 *     .allow(CommitCommand.class)
 *     .allow(BranchCommand.class, cmd -> !cmd.isDelete())
 *     .build();
 * }</pre>
 */
public final class CommandPolicy {

    private final boolean defaultAllow;
    private final Set<Class<? extends GitCommand>> unconditionalAllows;
    private final Map<Class<? extends GitCommand>, Predicate<GitCommand>> conditionalAllows;

    private CommandPolicy(Builder builder) {
        this.defaultAllow = builder.defaultAllow;
        this.unconditionalAllows = Set.copyOf(builder.unconditionalAllows);
        this.conditionalAllows = Map.copyOf(builder.conditionalAllows);
    }

    /**
     * Check if the given command is allowed by this policy.
     */
    public boolean isAllowed(GitCommand cmd) {
        Class<? extends GitCommand> type = cmd.getClass();

        // Check conditional first (more specific)
        Predicate<GitCommand> condition = conditionalAllows.get(type);
        if (condition != null) {
            return condition.test(cmd);
        }

        // Check unconditional allow
        if (unconditionalAllows.contains(type)) {
            return true;
        }

        return defaultAllow;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private boolean defaultAllow = false;
        private final Set<Class<? extends GitCommand>> unconditionalAllows = new HashSet<>();
        private final Map<Class<? extends GitCommand>, Predicate<GitCommand>> conditionalAllows = new HashMap<>();

        /**
         * Deny commands by default unless explicitly allowed.
         */
        public Builder denyByDefault() {
            this.defaultAllow = false;
            return this;
        }

        /**
         * Allow commands by default unless explicitly denied.
         */
        public Builder allowByDefault() {
            this.defaultAllow = true;
            return this;
        }

        /**
         * Allow all instances of a command type.
         */
        public Builder allow(Class<? extends GitCommand> type) {
            unconditionalAllows.add(type);
            return this;
        }

        /**
         * Allow instances of a command type when the condition is met.
         *
         * @param type the command class
         * @param condition predicate that returns true if command should be allowed
         */
        @SuppressWarnings("unchecked")
        public <T extends GitCommand> Builder allow(Class<T> type, Predicate<T> condition) {
            conditionalAllows.put(type, (Predicate<GitCommand>) condition);
            return this;
        }

        public CommandPolicy build() {
            return new CommandPolicy(this);
        }
    }
}
