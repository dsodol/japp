package com.sodol.git_warp_drive.commit;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class CommitOptions {
    private CommitOptions() {}
    
    public static Option message(String msg) {
        Objects.requireNonNull(msg);
        return cmd -> cmd.addOption("--message", msg);
    }
    
    public static Option all() {
        return cmd -> cmd.addOption("--all");
    }
    
    public static Option amend() {
        return cmd -> cmd.addOption("--amend");
    }
    
    public static Option noEdit() {
        return cmd -> cmd.addOption("--no-edit");
    }
    
    public static Option allowEmpty() {
        return cmd -> cmd.addOption("--allow-empty");
    }
    
    public static Option allowEmptyMessage() {
        return cmd -> cmd.addOption("--allow-empty-message");
    }
    
    public static Option author(String author) {
        Objects.requireNonNull(author);
        return cmd -> cmd.addOption("--author", author);
    }
    
    public static Option date(String date) {
        Objects.requireNonNull(date);
        return cmd -> cmd.addOption("--date", date);
    }
}
