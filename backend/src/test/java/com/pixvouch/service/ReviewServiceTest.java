package com.pixvouch.service;

import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.ReviewDetailResponse;
import com.pixvouch.dto.ReviewImageUrls;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.time.Instant;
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
class ReviewServiceTest {

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private DesignReviewRepository designReviewRepository;

    @Mock
    private FeedbackPinRepository feedbackPinRepository;

    @Mock
    private ApprovalRepository approvalRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private PixelDiffService pixelDiffService;

    @Mock
    private ProjectCacheService projectCacheService;

    @Mock
    private WebCaptureService webCaptureService;

    @InjectMocks
    private ReviewService reviewService;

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
        ownerDev = buildUser(1L, "Dev Owner", "dev1@pixvouch.dev", Role.DEVELOPER);
        otherDev = buildUser(2L, "Other Dev", "dev2@pixvouch.dev", Role.DEVELOPER);
        manager = buildUser(3L, "Manager", "mgr@pixvouch.dev", Role.MANAGER);
        assignedClient = buildUser(4L, "Client One", "client1@acme.com", Role.CLIENT);
        otherClient = buildUser(5L, "Client Two", "client2@beta.com", Role.CLIENT);

        project = new Project("Checkout", "Acme", ownerDev, assignedClient);
        project.setId(10L);
        project.setCreatedAt(Instant.parse("2026-12-27T07:00:00Z"));

        ownerDevPrincipal = UserPrincipal.from(ownerDev);
        otherDevPrincipal = UserPrincipal.from(otherDev);
        managerPrincipal = UserPrincipal.from(manager);
        assignedClientPrincipal = UserPrincipal.from(assignedClient);
        otherClientPrincipal = UserPrincipal.from(otherClient);
    }

    @Test
    void createReview_autoIncrementsVersionFromV1ToV2AndSavesDiff() {
        MockMultipartFile designFile = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});
        MockMultipartFile buildFile = new MockMultipartFile("buildImage", "build.png", "image/png", new byte[]{2});
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        FileStorageService.ValidatedImage validatedDesign = new FileStorageService.ValidatedImage(new byte[]{1}, img, ".png");
        FileStorageService.ValidatedImage validatedBuild = new FileStorageService.ValidatedImage(new byte[]{2}, img, ".png");

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(fileStorageService.validateImage(designFile, "designImage")).thenReturn(validatedDesign);
        when(fileStorageService.validateImage(buildFile, "buildImage")).thenReturn(validatedBuild);
        when(pixelDiffService.compare(img, img, null)).thenReturn(
                new PixelDiffService.PixelDiffResult(new BigDecimal("98.50"), 100L, 2L, new byte[]{9, 8})
        );
        when(designReviewRepository.findMaxVersionNumber(10L, "Checkout Screen"))
                .thenReturn(0)
                .thenReturn(1);
        when(fileStorageService.storeValidatedImage(validatedDesign)).thenReturn("design-uuid.png");
        when(fileStorageService.storeValidatedImage(validatedBuild)).thenReturn("build-uuid.png");
        when(fileStorageService.storeDiffPng(any())).thenReturn("diff-uuid.png");
        when(designReviewRepository.save(any(DesignReview.class))).thenAnswer(invocation -> {
            DesignReview r = invocation.getArgument(0);
            r.setId(r.getVersionNumber() == 1 ? 100L : 101L);
            r.setCreatedAt(Instant.now());
            return r;
        });

        ReviewSummaryResponse v1 = reviewService.createReview(10L, "  Checkout Screen  ", designFile, buildFile, null, ownerDevPrincipal);
        ReviewSummaryResponse v2 = reviewService.createReview(10L, "Checkout Screen", designFile, buildFile, null, managerPrincipal);

        assertThat(v1.versionNumber()).isEqualTo(1);
        assertThat(v1.matchScore()).isEqualByComparingTo("98.50");
        assertThat(v1.status()).isEqualTo(ReviewStatus.PENDING);
        assertThat(v1.imageUrls().design()).isEqualTo("/api/v1/reviews/100/images/design");
        assertThat(v1.imageUrls().build()).isEqualTo("/api/v1/reviews/100/images/build");
        assertThat(v1.imageUrls().diff()).isEqualTo("/api/v1/reviews/100/images/diff");

        assertThat(v2.versionNumber()).isEqualTo(2);
        assertThat(v2.id()).isEqualTo(101L);
    }

    @Test
    void createReview_asClient_throwsAccessForbidden() {
        MockMultipartFile file = new MockMultipartFile("designImage", "a.png", "image/png", new byte[]{1});

        assertThatThrownBy(() -> reviewService.createReview(10L, "Home", file, file, null, assignedClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(designReviewRepository, never()).save(any());
    }

    @Test
    void createReview_asNonOwningDeveloper_throwsAccessForbidden() {
        MockMultipartFile file = new MockMultipartFile("designImage", "a.png", "image/png", new byte[]{1});
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> reviewService.createReview(10L, "Home", file, file, null, otherDevPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(designReviewRepository, never()).save(any());
    }

    @Test
    void createReview_whenDbSaveFails_cleansUpWrittenFiles() {
        MockMultipartFile designFile = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});
        MockMultipartFile buildFile = new MockMultipartFile("buildImage", "build.png", "image/png", new byte[]{2});
        BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
        FileStorageService.ValidatedImage vd = new FileStorageService.ValidatedImage(new byte[]{1}, img, ".png");
        FileStorageService.ValidatedImage vb = new FileStorageService.ValidatedImage(new byte[]{2}, img, ".png");

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(fileStorageService.validateImage(designFile, "designImage")).thenReturn(vd);
        when(fileStorageService.validateImage(buildFile, "buildImage")).thenReturn(vb);
        when(pixelDiffService.compare(img, img, null)).thenReturn(
                new PixelDiffService.PixelDiffResult(new BigDecimal("100.00"), 16L, 0L, new byte[]{5})
        );
        when(designReviewRepository.findMaxVersionNumber(10L, "Home")).thenReturn(0);
        when(fileStorageService.storeValidatedImage(vd)).thenReturn("d.png");
        when(fileStorageService.storeValidatedImage(vb)).thenReturn("b.png");
        when(fileStorageService.storeDiffPng(any())).thenReturn("diff.png");
        when(designReviewRepository.save(any())).thenThrow(new RuntimeException("DB error"));

        assertThatThrownBy(() -> reviewService.createReview(10L, "Home", designFile, buildFile, null, ownerDevPrincipal))
                .isInstanceOf(RuntimeException.class);

        verify(fileStorageService).deleteQuietly("d.png");
        verify(fileStorageService).deleteQuietly("b.png");
        verify(fileStorageService).deleteQuietly("diff.png");
    }

    @Test
    void listProjectReviews_asAssignedClient_returnsCachedOpenPinCountAndApprovalSummary() {
        ApprovalResponse approval = new ApprovalResponse(
                50L, 100L, 4L, "Client One", "Looks pixel perfect", Instant.parse("2026-12-27T08:00:00Z")
        );
        ReviewSummaryResponse cachedSummary = new ReviewSummaryResponse(
                100L, 10L, "Landing", 1, new BigDecimal("95.00"), ReviewStatus.APPROVED,
                ReviewImageUrls.forReview(100L, true), 2L, approval, Instant.parse("2026-12-27T07:05:00Z")
        );

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(projectCacheService.getProjectReviewSummaries(10L)).thenReturn(List.of(cachedSummary));

        List<ReviewSummaryResponse> results = reviewService.listProjectReviews(10L, assignedClientPrincipal);

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().openPinCount()).isEqualTo(2L);
        assertThat(results.getFirst().approval()).isNotNull();
        assertThat(results.getFirst().approval().approvedByName()).isEqualTo("Client One");
    }

    @Test
    void listProjectReviews_asUnassignedClient_throwsAccessForbidden() {
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));

        assertThatThrownBy(() -> reviewService.listProjectReviews(10L, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);
    }

    @Test
    void getReviewDetail_returnsOrderedPinsAndApproval() {
        DesignReview review = buildReview(100L, project, "Landing", 1, ReviewStatus.NEEDS_CHANGES);
        FeedbackPin openPin = new FeedbackPin(review, assignedClient, new BigDecimal("12.50"), new BigDecimal("34.00"), "Fix padding");
        openPin.setId(1L);
        openPin.setCreatedAt(Instant.parse("2026-12-27T07:10:00Z"));
        FeedbackPin resolvedPin = new FeedbackPin(review, manager, new BigDecimal("50.00"), new BigDecimal("60.00"), "Font size");
        resolvedPin.setId(2L);
        resolvedPin.setStatus(PinStatus.RESOLVED);
        resolvedPin.setCreatedAt(Instant.parse("2026-12-27T07:15:00Z"));
        resolvedPin.setResolvedAt(Instant.parse("2026-12-27T07:20:00Z"));

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(feedbackPinRepository.findByReviewIdOrderByCreatedAtAscIdAsc(100L)).thenReturn(List.of(openPin, resolvedPin));
        when(approvalRepository.findWithUserByReviewId(100L)).thenReturn(Optional.empty());

        ReviewDetailResponse detail = reviewService.getReviewDetail(100L, ownerDevPrincipal);

        assertThat(detail.id()).isEqualTo(100L);
        assertThat(detail.openPinCount()).isEqualTo(1L);
        assertThat(detail.pins()).hasSize(2);
        assertThat(detail.pins().getFirst().commentText()).isEqualTo("Fix padding");
        assertThat(detail.approval()).isNull();
    }

    @Test
    void loadReviewImage_validTypeAndAuthorizedUser_loadsImage() {
        DesignReview review = buildReview(100L, project, "Landing", 1, ReviewStatus.PENDING);
        FileStorageService.LoadedImage loadedImage = new FileStorageService.LoadedImage(
                new ByteArrayResource(new byte[]{1, 2, 3}),
                MediaType.IMAGE_PNG
        );
        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(fileStorageService.loadImage("diff.png")).thenReturn(loadedImage);

        FileStorageService.LoadedImage result = reviewService.loadReviewImage(100L, "diff", assignedClientPrincipal);

        assertThat(result.mediaType()).isEqualTo(MediaType.IMAGE_PNG);
        verify(fileStorageService).loadImage(eq("diff.png"));
    }

    @Test
    void loadReviewImage_invalidType_throwsBadRequest() {
        assertThatThrownBy(() -> reviewService.loadReviewImage(100L, "thumbnail", managerPrincipal))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("design, build, diff");
    }

    @Test
    void createReviewFromUrl_autoMatchesDesignDimensions_incrementsVersionAndEvictsCache() {
        MockMultipartFile designFile = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});
        BufferedImage designImg = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        BufferedImage buildImg = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        byte[] capturedPng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
        FileStorageService.ValidatedImage validatedDesign = new FileStorageService.ValidatedImage(new byte[]{1}, designImg, ".png");
        FileStorageService.ValidatedImage validatedBuild = new FileStorageService.ValidatedImage(capturedPng, buildImg, ".png");

        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        when(fileStorageService.validateImage(designFile, "designImage")).thenReturn(validatedDesign);
        when(webCaptureService.captureViewportScreenshot("https://example.com", 1280, 720)).thenReturn(capturedPng);
        when(fileStorageService.validateImageBytes(capturedPng, "capturedBuildImage")).thenReturn(validatedBuild);
        when(pixelDiffService.compare(designImg, buildImg, 10)).thenReturn(
                new PixelDiffService.PixelDiffResult(new BigDecimal("96.42"), 921600L, 33000L, new byte[]{7, 8})
        );
        when(designReviewRepository.findMaxVersionNumber(10L, "Live Landing")).thenReturn(1);
        when(fileStorageService.storeValidatedImage(validatedDesign)).thenReturn("design-url.png");
        when(fileStorageService.storeValidatedImage(validatedBuild)).thenReturn("build-url.png");
        when(fileStorageService.storeDiffPng(any())).thenReturn("diff-url.png");
        when(designReviewRepository.save(any(DesignReview.class))).thenAnswer(invocation -> {
            DesignReview saved = invocation.getArgument(0);
            saved.setId(205L);
            saved.setCreatedAt(Instant.now());
            return saved;
        });

        ReviewSummaryResponse response = reviewService.createReviewFromUrl(
                10L, "Live Landing", designFile, "https://example.com", null, null, 10, ownerDevPrincipal
        );

        assertThat(response.id()).isEqualTo(205L);
        assertThat(response.versionNumber()).isEqualTo(2);
        assertThat(response.matchScore()).isEqualByComparingTo("96.42");
        verify(webCaptureService).captureViewportScreenshot("https://example.com", 1280, 720);
        verify(projectCacheService).evictProjectReviews(10L);
    }

    @Test
    void createReviewFromUrl_explicitViewportAndValidationAndRbacChecks() {
        MockMultipartFile designFile = new MockMultipartFile("designImage", "design.png", "image/png", new byte[]{1});

        // Client cannot capture reviews
        assertThatThrownBy(() -> reviewService.createReviewFromUrl(
                10L, "Mobile", designFile, "https://example.com", 390, 844, null, assignedClientPrincipal
        )).isInstanceOf(AccessForbiddenException.class);

        // Only one viewport dimension supplied -> 400
        assertThatThrownBy(() -> reviewService.createReviewFromUrl(
                10L, "Mobile", designFile, "https://example.com", 390, null, null, ownerDevPrincipal
        )).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("viewportWidth and viewportHeight");

        // Non-owning developer cannot capture reviews
        when(projectRepository.findWithUsersById(10L)).thenReturn(Optional.of(project));
        assertThatThrownBy(() -> reviewService.createReviewFromUrl(
                10L, "Mobile", designFile, "https://example.com", 390, 844, null, otherDevPrincipal
        )).isInstanceOf(AccessForbiddenException.class);

        verify(webCaptureService, never()).captureViewportScreenshot(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    private User buildUser(Long id, String name, String email, Role role) {
        User u = new User(name, email, "$2a$10$hash", role);
        u.setId(id);
        return u;
    }

    private DesignReview buildReview(Long id, Project project, String screen, int version, ReviewStatus status) {
        DesignReview r = new DesignReview(project, screen, version, "design.png", "build.png", "diff.png", new BigDecimal("95.00"));
        r.setId(id);
        r.setStatus(status);
        r.setCreatedAt(Instant.parse("2026-12-27T07:05:00Z"));
        return r;
    }
}
