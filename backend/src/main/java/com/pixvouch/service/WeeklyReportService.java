package com.pixvouch.service;

import com.pixvouch.dto.GenerateWeeklyReportRequest;
import com.pixvouch.dto.ScreenProgressItem;
import com.pixvouch.dto.WeeklyReportMetrics;
import com.pixvouch.dto.WeeklyReportResponse;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.WeeklyReport;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.repository.WeeklyReportRepository;
import com.pixvouch.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WeeklyReportService {

    public record ReportPdfDownload(FileStorageService.LoadedPdf pdf, String filename) {
    }

    private final ProjectRepository projectRepository;
    private final DesignReviewRepository designReviewRepository;
    private final FeedbackPinRepository feedbackPinRepository;
    private final ApprovalRepository approvalRepository;
    private final WeeklyReportRepository weeklyReportRepository;
    private final WeeklyReportPdfGenerator pdfGenerator;
    private final FileStorageService fileStorageService;
    private final ProjectCacheService projectCacheService;

    public WeeklyReportService(
            ProjectRepository projectRepository,
            DesignReviewRepository designReviewRepository,
            FeedbackPinRepository feedbackPinRepository,
            ApprovalRepository approvalRepository,
            WeeklyReportRepository weeklyReportRepository,
            WeeklyReportPdfGenerator pdfGenerator,
            FileStorageService fileStorageService,
            ProjectCacheService projectCacheService
    ) {
        this.projectRepository = projectRepository;
        this.designReviewRepository = designReviewRepository;
        this.feedbackPinRepository = feedbackPinRepository;
        this.approvalRepository = approvalRepository;
        this.weeklyReportRepository = weeklyReportRepository;
        this.pdfGenerator = pdfGenerator;
        this.fileStorageService = fileStorageService;
        this.projectCacheService = projectCacheService;
    }

    @Transactional
    public WeeklyReportResponse generateWeeklyReport(
            Long projectId,
            GenerateWeeklyReportRequest request,
            UserPrincipal currentUser
    ) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to generate weekly reports");
        }

        Project project = projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));

        ProjectAccessPolicy.assertCanManage(
                project,
                currentUser,
                "Only the project owner or a manager can generate weekly reports"
        );

        DateRange range = resolveDateRange(request);
        Instant startInstant = range.weekStart().atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endExclusive = range.weekEnd().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<DesignReview> reviews = designReviewRepository
                .findByProjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(
                        projectId, startInstant, endExclusive
                );
        List<FeedbackPin> pins = feedbackPinRepository
                .findByProjectIdAndCreatedAtWindow(projectId, startInstant, endExclusive);
        List<Approval> approvals = approvalRepository
                .findByProjectIdAndApprovedAtWindow(projectId, startInstant, endExclusive);

        WeeklyReportMetrics metrics = computeMetrics(reviews, pins, approvals);
        String summaryText = buildSummaryText(project, range.weekStart(), range.weekEnd(), metrics, approvals);

        byte[] pdfBytes = pdfGenerator.generatePdf(
                project,
                range.weekStart(),
                range.weekEnd(),
                summaryText,
                metrics,
                approvals
        );

        String storedPdfPath = null;
        try {
            storedPdfPath = fileStorageService.storeReportPdf(pdfBytes);
            WeeklyReport report = new WeeklyReport(project, range.weekStart(), range.weekEnd(), summaryText, storedPdfPath);
            WeeklyReport saved = weeklyReportRepository.save(report);
            projectCacheService.evictWeeklyReports(projectId);
            return WeeklyReportResponse.from(saved, metrics);
        } catch (RuntimeException ex) {
            fileStorageService.deleteQuietly(storedPdfPath);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<WeeklyReportResponse> listWeeklyReports(Long projectId, UserPrincipal currentUser) {
        Project project = projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));

        ProjectAccessPolicy.assertCanView(
                project,
                currentUser,
                "You do not have permission to view weekly reports for this project"
        );

        return projectCacheService.getProjectWeeklyReports(projectId);
    }

    @Transactional(readOnly = true)
    public ReportPdfDownload loadReportPdf(Long reportId, UserPrincipal currentUser) {
        WeeklyReport report = weeklyReportRepository.findWithProjectById(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Weekly report not found with id: " + reportId));

        ProjectAccessPolicy.assertCanView(
                report.getProject(),
                currentUser,
                "You do not have permission to download this weekly report"
        );

        FileStorageService.LoadedPdf loadedPdf = fileStorageService.loadReportPdf(report.getPdfPath());
        String filename = String.format(
                "pixvouch-weekly-report-project-%d-%s-to-%s.pdf",
                report.getProject().getId(),
                report.getWeekStart(),
                report.getWeekEnd()
        );
        return new ReportPdfDownload(loadedPdf, filename);
    }

    private DateRange resolveDateRange(GenerateWeeklyReportRequest request) {
        LocalDate start = request != null ? request.weekStart() : null;
        LocalDate end = request != null ? request.weekEnd() : null;

        if (start == null && end == null) {
            end = LocalDate.now(ZoneOffset.UTC);
            start = end.minusDays(6);
        } else if (start == null) {
            start = end.minusDays(6);
        } else if (end == null) {
            end = start.plusDays(6);
        }

        if (end.isBefore(start)) {
            throw new BadRequestException("weekEnd must be on or after weekStart");
        }
        return new DateRange(start, end);
    }

    private WeeklyReportMetrics computeMetrics(
            List<DesignReview> reviews,
            List<FeedbackPin> pins,
            List<Approval> approvals
    ) {
        int totalReviews = reviews.size();
        int approvedReviews = 0;
        int needsChangesReviews = 0;
        int pendingReviews = 0;
        BigDecimal scoreSum = BigDecimal.ZERO;

        Map<String, List<DesignReview>> byScreen = new LinkedHashMap<>();
        for (DesignReview review : reviews) {
            switch (review.getStatus()) {
                case APPROVED -> approvedReviews++;
                case NEEDS_CHANGES -> needsChangesReviews++;
                case PENDING -> pendingReviews++;
            }
            scoreSum = scoreSum.add(review.getMatchScore() != null ? review.getMatchScore() : BigDecimal.ZERO);
            byScreen.computeIfAbsent(review.getScreenName(), ignored -> new ArrayList<>()).add(review);
        }

        BigDecimal averageMatchScore = totalReviews == 0
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : scoreSum.divide(BigDecimal.valueOf(totalReviews), 2, RoundingMode.HALF_UP);

        long openPins = pins.stream().filter(pin -> pin.getStatus() == PinStatus.OPEN).count();
        long resolvedPins = pins.stream().filter(pin -> pin.getStatus() == PinStatus.RESOLVED).count();

        List<ScreenProgressItem> screenProgress = new ArrayList<>();
        for (Map.Entry<String, List<DesignReview>> entry : byScreen.entrySet()) {
            List<DesignReview> versions = entry.getValue().stream()
                    .sorted(Comparator.comparingInt(DesignReview::getVersionNumber))
                    .toList();
            DesignReview earliest = versions.getFirst();
            DesignReview latest = versions.getLast();
            BigDecimal firstScore = earliest.getMatchScore().setScale(2, RoundingMode.HALF_UP);
            BigDecimal latestScore = latest.getMatchScore().setScale(2, RoundingMode.HALF_UP);
            BigDecimal delta = latestScore.subtract(firstScore).setScale(2, RoundingMode.HALF_UP);

            screenProgress.add(new ScreenProgressItem(
                    entry.getKey(),
                    earliest.getVersionNumber(),
                    latest.getVersionNumber(),
                    versions.size(),
                    firstScore,
                    latestScore,
                    delta,
                    latest.getStatus()
            ));
        }

        return new WeeklyReportMetrics(
                totalReviews,
                approvedReviews,
                needsChangesReviews,
                pendingReviews,
                averageMatchScore,
                openPins,
                resolvedPins,
                approvals.size(),
                screenProgress
        );
    }

    private String buildSummaryText(
            Project project,
            LocalDate weekStart,
            LocalDate weekEnd,
            WeeklyReportMetrics metrics,
            List<Approval> approvals
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Weekly Visual QA Summary for ")
                .append(project.getName())
                .append(" (Client: ").append(project.getClientName()).append(")\n")
                .append("Period: ").append(weekStart).append(" to ").append(weekEnd).append("\n\n")
                .append("Overview:\n")
                .append("- Reviews Uploaded: ").append(metrics.totalReviews())
                .append(" (Approved: ").append(metrics.approvedReviews())
                .append(", Needs Changes: ").append(metrics.needsChangesReviews())
                .append(", Pending: ").append(metrics.pendingReviews()).append(")\n")
                .append("- Average Visual Match Score: ").append(metrics.averageMatchScore()).append("%\n")
                .append("- Feedback Pins: ").append(metrics.openPins()).append(" open, ")
                .append(metrics.resolvedPins()).append(" resolved\n")
                .append("- Formal Approvals Recorded: ").append(metrics.approvalsCount()).append("\n");

        if (!metrics.screenProgress().isEmpty()) {
            sb.append("\nScreen Version Progress:\n");
            for (ScreenProgressItem item : metrics.screenProgress()) {
                sb.append("- ").append(item.screenName()).append(": ");
                if (item.earliestVersion() == item.latestVersion()) {
                    sb.append("v").append(item.latestVersion())
                            .append(" at ").append(item.latestMatchScore()).append("%");
                } else {
                    String sign = item.scoreDelta().compareTo(BigDecimal.ZERO) > 0 ? "+" : "";
                    sb.append("v").append(item.earliestVersion()).append(" (").append(item.firstMatchScore()).append("%) -> ")
                            .append("v").append(item.latestVersion()).append(" (").append(item.latestMatchScore()).append("%) [")
                            .append(sign).append(item.scoreDelta()).append("%]");
                }
                sb.append(" — ").append(item.latestStatus()).append("\n");
            }
        }

        if (!approvals.isEmpty()) {
            sb.append("\nFormal Approvals:\n");
            for (Approval approval : approvals) {
                sb.append("- ").append(approval.getReview().getScreenName())
                        .append(" v").append(approval.getReview().getVersionNumber())
                        .append(" approved by ").append(approval.getApprovedBy().getFullName());
                if (approval.getNotes() != null && !approval.getNotes().isBlank()) {
                    sb.append(" (\"").append(approval.getNotes()).append("\")");
                }
                sb.append("\n");
            }
        }

        return sb.toString().trim();
    }

    private record DateRange(LocalDate weekStart, LocalDate weekEnd) {
    }
}
