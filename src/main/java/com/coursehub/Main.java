package com.coursehub;

import com.coursehub.config.DatabaseConfig;
import com.coursehub.model.SectionOffering;
import com.coursehub.model.TimetableEntry;
import com.coursehub.service.RegistrationService;

import java.util.List;

/**
 * Simple CLI demo runner to verify PostgreSQL connectivity and display live CourseHub data.
 */
public class Main {
    public static void main(String[] args) {
        DatabaseConfig config = new DatabaseConfig();
        RegistrationService service = new RegistrationService(config);

        System.out.println("=== CourseHub — Connected to " + config.getJdbcUrl() + " ===\n");

        List<SectionOffering> offerings = service.listSectionOfferings("2026-2027", "ODD");
        System.out.println("Available Sections (2026-2027 ODD):");
        System.out.printf("%-8s %-4s %-28s %-14s %6s %8s %8s%n",
                "COURSE", "SEC", "TITLE", "INSTRUCTOR", "CAP", "ENROLLED", "WAITING");
        for (SectionOffering o : offerings) {
            System.out.printf("%-8s %-4s %-28s %-14s %6d %8d %8d%n",
                    o.courseCode(), o.sectionCode(), o.courseName(),
                    o.instructorName(), o.capacity(), o.enrolledCount(), o.waitingCount());
        }

        System.out.println("\nWeekly Timetable for CS23B001 (2026-2027 ODD):");
        List<TimetableEntry> timetable = service.getStudentTimetable("CS23B001", "2026-2027", "ODD");
        for (TimetableEntry t : timetable) {
            System.out.printf("  %-3s %s-%s  %s-%s (%s)%n",
                    t.dayOfWeek(), t.startTime(), t.endTime(),
                    t.courseCode(), t.sectionCode(), t.room());
        }
    }
}
