package com.coursehub.model;

import java.util.List;

public record DropResult(
        long droppedEnrollmentId,
        Long promotedStudentId,
        Long promotedEnrollmentId,
        List<Long> skippedStudentIds,
        String message
) {}
