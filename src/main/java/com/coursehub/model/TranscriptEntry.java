package com.coursehub.model;

import java.math.BigDecimal;

public record TranscriptEntry(
        String academicYear,
        String term,
        String courseCode,
        String courseName,
        int credits,
        String finalGrade,
        BigDecimal gradePoints
) {}
