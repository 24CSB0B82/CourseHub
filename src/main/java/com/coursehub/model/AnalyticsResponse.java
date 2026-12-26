package com.coursehub.model;

import java.util.List;

public record AnalyticsResponse(
        List<SectionOffering> sections,
        List<DepartmentSummary> departments,
        List<CourseDemand> demandRanking
) {}
