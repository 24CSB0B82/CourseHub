package com.coursehub.model;

public record CourseDemand(
        int demandRank,
        String courseCode,
        String courseName,
        int enrolled,
        int waitlisted,
        int totalDemand
) {}
