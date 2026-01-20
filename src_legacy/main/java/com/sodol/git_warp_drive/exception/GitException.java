package com.sodol.git_warp_drive.exception;

public class GitException extends RuntimeException {
    public GitException(String message) { super(message); }
    public GitException(String message, Throwable cause) { super(message, cause); }
}
