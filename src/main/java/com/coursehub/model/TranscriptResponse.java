package com.coursehub.model;

import java.math.BigDecimal;
import java.util.List;

public record TranscriptResponse(
        String rollNumber,
        BigDecimal cumulativeGpa,
        int totalCredits,
        List<TranscriptEntry> courses
) {}
