package com.coursehub.model;

public record DepartmentSummary(
        String departmentCode,
        String departmentName,
        int coursesOffered,
        int activeEnrollments,
        int distinctStudents
) {}
