package com.pixvouch.dto;

import com.pixvouch.entity.WeeklyReport;

import java.time.Instant;
import java.time.LocalDate;

public record WeeklyReportResponse(
        Long id,
        Long projectId,
        String projectName,
        String clientName,
        LocalDate weekStart,
        LocalDate weekEnd,
        String summaryText,
        String pdfDownloadUrl,
        WeeklyReportMetrics metrics,
        Instant createdAt
) {
    public static WeeklyReportResponse from(WeeklyReport report, WeeklyReportMetrics metrics) {
        String downloadUrl = (report.getPdfPath() != null && !report.getPdfPath().isBlank())
                ? "/api/v1/reports/" + report.getId() + "/pdf"
                : null;
        return new WeeklyReportResponse(
                report.getId(),
                report.getProject().getId(),
                report.getProject().getName(),
                report.getProject().getClientName(),
                report.getWeekStart(),
                report.getWeekEnd(),
                report.getSummaryText(),
                downloadUrl,
                metrics,
                report.getCreatedAt()
        );
    }
}
