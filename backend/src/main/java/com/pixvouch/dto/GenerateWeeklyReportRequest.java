package com.pixvouch.dto;

import java.time.LocalDate;

public record GenerateWeeklyReportRequest(
        LocalDate weekStart,
        LocalDate weekEnd
) {
}
