package com.coursehub.model;

public record StudentSummary(
        long studentId,
        String rollNumber,
        String fullName,
        String departmentCode,
        String status
) {}
