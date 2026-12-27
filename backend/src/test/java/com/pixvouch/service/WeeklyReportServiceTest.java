package com.pixvouch.service;

import com.pixvouch.dto.GenerateWeeklyReportRequest;
import com.pixvouch.dto.ScreenProgressItem;
import com.pixvouch.dto.WeeklyReportResponse;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.entity.WeeklyReport;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.repository.WeeklyReportRepository;
import com.pixvouch.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WeeklyReportServiceTest {

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private DesignReviewRepository designReviewRepository;

    @Mock
    private FeedbackPinRepository feedbackPinRepository;

    @Mock
    private ApprovalRepository approvalRepository;

    @Mock
    private WeeklyReportRepository weeklyReportRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private ProjectCacheService projectCacheService;

    private WeeklyReportService weeklyReportService;

    private User ownerDev;
    private User otherDev;
    private User manager;
    private User assignedClient;
    private User otherClient;
    private Project project;

    private UserPrincipal ownerDevPrincipal;
    private UserPrincipal otherDevPrincipal;
    private UserPrincipal managerPrincipal;
    private UserPrincipal assignedClientPrincipal;
    private UserPrincipal otherClientPrincipal;

    @BeforeEach
    void setUp() {
        WeeklyReportPdfGenerator realPdfGenerator = new WeeklyReportPdfGenerator();
        weeklyReportService = new WeeklyReportService(
                projectRepository,
                designReviewRepository,
                feedbackPinRepository,
                approvalRepository,
                weeklyReportRepository,
                realPdfGenerator,
                fileStorageService,
                projectCacheService
        );

        ownerDev = buildUser(1L, "Dev Owner", "dev1@pixvouch.dev", Role.DEVELOPER);
        otherDev = buildUser(2L, "Other Dev", "dev2@pixvouch.dev", Role.DEVELOPER);
        manager = buildUser(3L, "Manager", "mgr@pixvouch.dev", Role.MANAGER);
        assignedClient = buildUser(4L, "Client One", "client1@acme.com", Role.CLIENT);
        otherClient = buildUser(5L, "Client Two", "client2@beta.com", Role.CLIENT);

        project = new Project("Landing Redesign", "Acme Corp", ownerDev, assignedClient);
        project.setId(10L);

        ownerDevPrincipal = UserPrincipal.from(ownerDev);
        otherDevPrincipal = UserPrincipal.from(otherDev);
        managerPrincipal = UserPrincipal.from(manager);
        assignedClientPrincipal = UserPrincipal.from(assignedClient);
        otherClientPrincipal = UserPrincipal.from(otherClient);
    }

    @Test
    void generateWeeklyReport_aggregatesReviewsDeltasPinsApprovalsAndProducesValidPdf() {
        LocalDate weekStart = LocalDate.of(2026, 12, 21);
        LocalDate weekEnd = LocalDate.of(2026, 12, 27);

        DesignReview v1 = buildReview(100L, "Landing Hero", 1, new BigDecimal("82.40"), ReviewStatus.NEEDS_CHANGES);
        DesignReview v2 = buildReview(101L, "Landing Hero", 2, new BigDecimal("99.15"), ReviewStatus.APPROVED);
        DesignReview pricingV1 = buildReview(102L, "Pricing Table", 1, new BigDecimal("94.00"), ReviewStatus.PENDING);

        FeedbackPin resolvedPin = new FeedbackPin(v1, assignedClient, new BigDecimal("50.00"), new BigDecimal("20.00"), "Shift CTA");
        resolvedPin.setStatus(PinStatus.RESOLVED);
        FeedbackPin openPin = new FeedbackPin(pricingV1, manager, new BigDecimal("12.00"), new BigDecimal("40.00"), "Adjust tier gap");
        openPin.setStatus(PinStatus.OPEN);

        Approval approval = new Approval(v2, assignedClient, "Ready to ship");
        approval.setId(700L);
        approval.setApprovedAt(Instant.parse("2026-12-26T15:30:00Z"));

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(designReviewRepository.findByProjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(
                eq(10L), any(Instant.class), any(Instant.class)
        )).thenReturn(List.of(v1, v2, pricingV1));
        when(feedbackPinRepository.findByProjectIdAndCreatedAtWindow(eq(10L), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(resolvedPin, openPin));
        when(approvalRepository.findByProjectIdAndApprovedAtWindow(eq(10L), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(approval));
        when(fileStorageService.storeReportPdf(any(byte[].class))).thenReturn("reports/test-uuid.pdf");
        when(weeklyReportRepository.save(any(WeeklyReport.class))).thenAnswer(invocation -> {
            WeeklyReport saved = invocation.getArgument(0);
            saved.setId(900L);
            saved.setCreatedAt(Instant.parse("2026-12-27T09:00:00Z"));
            return saved;
        });

        WeeklyReportResponse response = weeklyReportService.generateWeeklyReport(
                10L,
                new GenerateWeeklyReportRequest(weekStart, weekEnd),
                ownerDevPrincipal
        );

        assertThat(response.id()).isEqualTo(900L);
        assertThat(response.weekStart()).isEqualTo(weekStart);
        assertThat(response.weekEnd()).isEqualTo(weekEnd);
        assertThat(response.pdfDownloadUrl()).isEqualTo("/api/v1/reports/900/pdf");
        assertThat(response.summaryText()).contains("Landing Redesign", "Landing Hero", "+16.75%", "Client One");

        assertThat(response.metrics().totalReviews()).isEqualTo(3);
        assertThat(response.metrics().approvedReviews()).isEqualTo(1);
        assertThat(response.metrics().needsChangesReviews()).isEqualTo(1);
        assertThat(response.metrics().pendingReviews()).isEqualTo(1);
        assertThat(response.metrics().averageMatchScore()).isEqualByComparingTo("91.85");
        assertThat(response.metrics().openPins()).isEqualTo(1L);
        assertThat(response.metrics().resolvedPins()).isEqualTo(1L);
        assertThat(response.metrics().approvalsCount()).isEqualTo(1);

        assertThat(response.metrics().screenProgress()).hasSize(2);
        ScreenProgressItem landingProgress = response.metrics().screenProgress().getFirst();
        assertThat(landingProgress.screenName()).isEqualTo("Landing Hero");
        assertThat(landingProgress.earliestVersion()).isEqualTo(1);
        assertThat(landingProgress.latestVersion()).isEqualTo(2);
        assertThat(landingProgress.scoreDelta()).isEqualByComparingTo("16.75");

        ArgumentCaptor<byte[]> pdfCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(fileStorageService).storeReportPdf(pdfCaptor.capture());
        byte[] generatedPdf = pdfCaptor.getValue();
        assertThat(generatedPdf.length).isGreaterThan(500);
        assertThat(new String(generatedPdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        verify(projectCacheService).evictWeeklyReports(10L);
    }

    @Test
    void generateWeeklyReport_nullRequest_defaultsToLast7Days() {
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(designReviewRepository.findByProjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(
                eq(10L), any(Instant.class), any(Instant.class)
        )).thenReturn(List.of());
        when(feedbackPinRepository.findByProjectIdAndCreatedAtWindow(eq(10L), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of());
        when(approvalRepository.findByProjectIdAndApprovedAtWindow(eq(10L), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of());
        when(fileStorageService.storeReportPdf(any())).thenReturn("reports/default.pdf");
        when(weeklyReportRepository.save(any(WeeklyReport.class))).thenAnswer(invocation -> {
            WeeklyReport saved = invocation.getArgument(0);
            saved.setId(901L);
            saved.setCreatedAt(Instant.now());
            return saved;
        });

        WeeklyReportResponse response = weeklyReportService.generateWeeklyReport(10L, null, managerPrincipal);

        assertThat(response.weekEnd()).isEqualTo(response.weekStart().plusDays(6));
        assertThat(response.metrics().totalReviews()).isZero();
        assertThat(response.metrics().averageMatchScore()).isEqualByComparingTo("0.00");
    }

    @Test
    void generateWeeklyReport_invalidDateRange_throwsBadRequest() {
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        GenerateWeeklyReportRequest invalid = new GenerateWeeklyReportRequest(
                LocalDate.of(2026, 12, 27),
                LocalDate.of(2026, 12, 20)
        );

        assertThatThrownBy(() -> weeklyReportService.generateWeeklyReport(10L, invalid, managerPrincipal))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("weekEnd");

        verify(weeklyReportRepository, never()).save(any());
    }

    @Test
    void generateWeeklyReport_asClient_throwsAccessForbidden() {
        assertThatThrownBy(() -> weeklyReportService.generateWeeklyReport(10L, null, assignedClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(weeklyReportRepository, never()).save(any());
    }

    @Test
    void generateWeeklyReport_asNonOwningDeveloper_throwsAccessForbidden() {
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> weeklyReportService.generateWeeklyReport(10L, null, otherDevPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(weeklyReportRepository, never()).save(any());
    }

    @Test
    void listWeeklyReports_enforcesRoleScopedAccessAndDelegatesToCache() {
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(projectCacheService.getProjectWeeklyReports(10L)).thenReturn(List.of());

        List<WeeklyReportResponse> clientResult = weeklyReportService.listWeeklyReports(10L, assignedClientPrincipal);
        assertThat(clientResult).isEmpty();
        verify(projectCacheService).getProjectWeeklyReports(10L);

        assertThatThrownBy(() -> weeklyReportService.listWeeklyReports(10L, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);
    }

    @Test
    void loadReportPdf_enforcesRoleScopedAccessAndReturnsFilename() {
        WeeklyReport report = new WeeklyReport(
                project,
                LocalDate.of(2026, 12, 21),
                LocalDate.of(2026, 12, 27),
                "Summary",
                "reports/abc.pdf"
        );
        report.setId(900L);

        when(weeklyReportRepository.findWithProjectById(900L)).thenReturn(Optional.of(report));
        when(fileStorageService.loadReportPdf("reports/abc.pdf")).thenReturn(
                new FileStorageService.LoadedPdf(new ByteArrayResource("%PDF-1.4".getBytes(StandardCharsets.US_ASCII)), MediaType.APPLICATION_PDF)
        );

        WeeklyReportService.ReportPdfDownload download = weeklyReportService.loadReportPdf(900L, assignedClientPrincipal);
        assertThat(download.filename()).isEqualTo("pixvouch-weekly-report-project-10-2026-12-21-to-2026-12-27.pdf");
        assertThat(download.pdf().mediaType()).isEqualTo(MediaType.APPLICATION_PDF);

        assertThatThrownBy(() -> weeklyReportService.loadReportPdf(900L, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);
    }

    private User buildUser(Long id, String name, String email, Role role) {
        User u = new User(name, email, "$2a$10$hash", role);
        u.setId(id);
        return u;
    }

    private DesignReview buildReview(Long id, String screen, int version, BigDecimal score, ReviewStatus status) {
        DesignReview r = new DesignReview(project, screen, version, "d.png", "b.png", "diff.png", score);
        r.setId(id);
        r.setStatus(status);
        r.setCreatedAt(Instant.parse("2026-12-24T10:00:00Z"));
        return r;
    }
}
