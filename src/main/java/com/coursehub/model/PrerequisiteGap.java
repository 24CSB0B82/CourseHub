package com.coursehub.model;

import java.math.BigDecimal;

public record PrerequisiteGap(
        String prerequisiteCourseCode,
        String requiredGrade,
        BigDecimal requiredPoints,
        BigDecimal studentBestPoints
) {}
