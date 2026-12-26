package com.coursehub.model;

public record SectionOffering(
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
        String status
) {}
