package com.pixvouch.controller;

import com.pixvouch.config.OpenApiConfig;
import com.pixvouch.dto.GenerateWeeklyReportRequest;
import com.pixvouch.dto.WeeklyReportResponse;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.WeeklyReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Weekly Reports", description = "Generate, archive, and export weekly Visual QA PDF reports")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class WeeklyReportController {

    private final WeeklyReportService weeklyReportService;

    public WeeklyReportController(WeeklyReportService weeklyReportService) {
        this.weeklyReportService = weeklyReportService;
    }

    @PostMapping("/projects/{projectId}/reports/weekly")
    @PreAuthorize("hasAnyRole('DEVELOPER', 'MANAGER')")
    @Operation(summary = "Generate and archive a weekly QA report with PDF export", responses = {
            @ApiResponse(responseCode = "201", description = "Weekly report generated and PDF saved"),
            @ApiResponse(responseCode = "400", description = "Invalid date range"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ResponseEntity<WeeklyReportResponse> generateWeeklyReport(
            @PathVariable Long projectId,
            @RequestBody(required = false) GenerateWeeklyReportRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(weeklyReportService.generateWeeklyReport(projectId, request, currentUser));
    }

    @GetMapping("/projects/{projectId}/reports/weekly")
    @Operation(summary = "List archived weekly reports for a project newest first", responses = {
            @ApiResponse(responseCode = "200", description = "Weekly reports retrieved"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ResponseEntity<List<WeeklyReportResponse>> listWeeklyReports(
            @PathVariable Long projectId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.ok(weeklyReportService.listWeeklyReports(projectId, currentUser));
    }

    @GetMapping("/reports/{reportId}/pdf")
    @Operation(summary = "Download the generated weekly report PDF", responses = {
            @ApiResponse(responseCode = "200", description = "PDF streamed as attachment"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Report or PDF file not found")
    })
    public ResponseEntity<Resource> downloadReportPdf(
            @PathVariable Long reportId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        WeeklyReportService.ReportPdfDownload download = weeklyReportService.loadReportPdf(reportId, currentUser);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.filename())
                .build();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .body(download.pdf().resource());
    }
}
