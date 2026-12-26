package com.coursehub.exception;

public class CourseHubException extends RuntimeException {
    public CourseHubException(String message) {
        super(message);
    }

    public CourseHubException(String message, Throwable cause) {
        super(message, cause);
    }
}
