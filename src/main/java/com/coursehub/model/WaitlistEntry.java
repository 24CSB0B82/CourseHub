package com.coursehub.model;

import java.time.OffsetDateTime;

public record WaitlistEntry(
        long waitlistId,
        long sectionId,
        long studentId,
        String rollNumber,
        String firstName,
        OffsetDateTime joinedAt,
        int fifoPosition,
        String status
) {}
