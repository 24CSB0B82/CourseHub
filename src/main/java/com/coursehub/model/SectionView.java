package com.coursehub.model;

/**
 * UI-friendly section offering enriched with the selected student's state.
 */
public record SectionView(
        long sectionId,
        String courseCode,
        String courseName,
        int credits,
        String sectionCode,
        String instructorName,
        int capacity,
        int enrolledCount,
        int availableSeats,
        int waitingCount,
        String status,
        String studentState
) {}
