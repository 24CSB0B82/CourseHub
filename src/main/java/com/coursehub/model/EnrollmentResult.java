package com.coursehub.model;

public record EnrollmentResult(
        long enrollmentId,
        long studentId,
        long sectionId,
        String status,
        String message
) {}
