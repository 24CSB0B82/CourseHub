package com.coursehub.model;

import java.time.LocalTime;

public record TimetableEntry(
        String courseCode,
        String sectionCode,
        String dayOfWeek,
        LocalTime startTime,
        LocalTime endTime,
        String room
) {}
