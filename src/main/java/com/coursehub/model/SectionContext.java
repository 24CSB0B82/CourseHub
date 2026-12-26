package com.coursehub.model;

import java.time.OffsetDateTime;

/**
 * Snapshot of section + semester + course metadata retrieved under a row lock.
 */
public record SectionContext(
        long sectionId,
        long courseId,
        String courseCode,
        int credits,
        long semesterId,
        String sectionStatus,
        int capacity,
        String courseStatus,
        String semesterStatus,
        OffsetDateTime registrationStart,
        OffsetDateTime registrationEnd,
        OffsetDateTime dropDeadline,
        int maxCredits
) {}
