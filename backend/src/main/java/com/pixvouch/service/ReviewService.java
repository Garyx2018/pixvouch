package com.pixvouch.service;

import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.FeedbackPinResponse;
import com.pixvouch.dto.ReviewDetailResponse;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.Role;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.ProjectRepository;
import com.pixvouch.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Locale;

@Service
public class ReviewService {

    private static final int MAX_SCREEN_NAME_LENGTH = 150;

    private final ProjectRepository projectRepository;
    private final DesignReviewRepository designReviewRepository;
    private final FeedbackPinRepository feedbackPinRepository;
    private final ApprovalRepository approvalRepository;
    private final FileStorageService fileStorageService;
    private final PixelDiffService pixelDiffService;
    private final ProjectCacheService projectCacheService;
    private final WebCaptureService webCaptureService;

    public ReviewService(
            ProjectRepository projectRepository,
            DesignReviewRepository designReviewRepository,
            FeedbackPinRepository feedbackPinRepository,
            ApprovalRepository approvalRepository,
            FileStorageService fileStorageService,
            PixelDiffService pixelDiffService,
            ProjectCacheService projectCacheService,
            WebCaptureService webCaptureService
    ) {
        this.projectRepository = projectRepository;
        this.designReviewRepository = designReviewRepository;
        this.feedbackPinRepository = feedbackPinRepository;
        this.approvalRepository = approvalRepository;
        this.fileStorageService = fileStorageService;
        this.pixelDiffService = pixelDiffService;
        this.projectCacheService = projectCacheService;
        this.webCaptureService = webCaptureService;
    }

    @Transactional
    public ReviewSummaryResponse createReview(
            Long projectId,
            String screenName,
            MultipartFile designImage,
            MultipartFile buildImage,
            Integer colorThreshold,
            UserPrincipal currentUser
    ) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to upload design reviews");
        }

        String normalizedScreenName = validateScreenName(screenName);

        Project project = projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));

        ProjectAccessPolicy.assertCanManage(
                project,
                currentUser,
                "Only the project owner or a manager can upload design reviews"
        );

        FileStorageService.ValidatedImage validatedDesign = fileStorageService.validateImage(designImage, "designImage");
        FileStorageService.ValidatedImage validatedBuild = fileStorageService.validateImage(buildImage, "buildImage");

        return persistReviewWithDiff(project, normalizedScreenName, validatedDesign, validatedBuild, colorThreshold);
    }

    @Transactional
    public ReviewSummaryResponse createReviewFromUrl(
            Long projectId,
            String screenName,
            MultipartFile designImage,
            String targetUrl,
            Integer viewportWidth,
            Integer viewportHeight,
            Integer colorThreshold,
            UserPrincipal currentUser
    ) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to upload design reviews");
        }

        String normalizedScreenName = validateScreenName(screenName);

        if ((viewportWidth == null) != (viewportHeight == null)) {
            throw new BadRequestException(
                    "Provide both viewportWidth and viewportHeight, or omit both to auto-match designImage dimensions"
            );
        }

        Project project = projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));

        ProjectAccessPolicy.assertCanManage(
                project,
                currentUser,
                "Only the project owner or a manager can upload design reviews"
        );

        FileStorageService.ValidatedImage validatedDesign = fileStorageService.validateImage(designImage, "designImage");

        int captureWidth = viewportWidth != null ? viewportWidth : validatedDesign.image().getWidth();
        int captureHeight = viewportHeight != null ? viewportHeight : validatedDesign.image().getHeight();

        byte[] capturedBuildBytes = webCaptureService.captureViewportScreenshot(targetUrl, captureWidth, captureHeight);
        FileStorageService.ValidatedImage validatedBuild = fileStorageService.validateImageBytes(capturedBuildBytes, "capturedBuildImage");

        return persistReviewWithDiff(project, normalizedScreenName, validatedDesign, validatedBuild, colorThreshold);
    }

    private ReviewSummaryResponse persistReviewWithDiff(
            Project project,
            String normalizedScreenName,
            FileStorageService.ValidatedImage validatedDesign,
            FileStorageService.ValidatedImage validatedBuild,
            Integer colorThreshold
    ) {
        PixelDiffService.PixelDiffResult diffResult = pixelDiffService.compare(
                validatedDesign.image(),
                validatedBuild.image(),
                colorThreshold
        );

        Long projectId = project.getId();
        int nextVersion = designReviewRepository.findMaxVersionNumber(projectId, normalizedScreenName) + 1;

        String designPath = null;
        String buildPath = null;
        String diffPath = null;
        try {
            designPath = fileStorageService.storeValidatedImage(validatedDesign);
            buildPath = fileStorageService.storeValidatedImage(validatedBuild);
            diffPath = fileStorageService.storeDiffPng(diffResult.diffPngBytes());

            DesignReview review = new DesignReview(
                    project,
                    normalizedScreenName,
                    nextVersion,
                    designPath,
                    buildPath,
                    diffPath,
                    diffResult.matchScore()
            );
            DesignReview savedReview = designReviewRepository.save(review);
            projectCacheService.evictProjectReviews(projectId);
            return ReviewSummaryResponse.from(savedReview, 0L, null);
        } catch (RuntimeException ex) {
            fileStorageService.deleteQuietly(designPath);
            fileStorageService.deleteQuietly(buildPath);
            fileStorageService.deleteQuietly(diffPath);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public List<ReviewSummaryResponse> listProjectReviews(Long projectId, UserPrincipal currentUser) {
        Project project = projectRepository.findWithUsersById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + projectId));

        ProjectAccessPolicy.assertCanView(
                project,
                currentUser,
                "You do not have permission to view reviews for this project"
        );

        return projectCacheService.getProjectReviewSummaries(projectId);
    }

    @Transactional(readOnly = true)
    public ReviewDetailResponse getReviewDetail(Long reviewId, UserPrincipal currentUser) {
        DesignReview review = findReviewWithProjectOrThrow(reviewId);
        ProjectAccessPolicy.assertCanView(
                review.getProject(),
                currentUser,
                "You do not have permission to view this review"
        );

        List<FeedbackPin> pins = feedbackPinRepository.findByReviewIdOrderByCreatedAtAscIdAsc(reviewId);
        long openPinCount = pins.stream()
                .filter(pin -> pin.getStatus() == PinStatus.OPEN)
                .count();
        List<FeedbackPinResponse> pinResponses = pins.stream()
                .map(FeedbackPinResponse::from)
                .toList();

        ApprovalResponse approval = approvalRepository.findWithUserByReviewId(reviewId)
                .map(ApprovalResponse::from)
                .orElse(null);

        return ReviewDetailResponse.from(review, openPinCount, pinResponses, approval);
    }

    @Transactional(readOnly = true)
    public FileStorageService.LoadedImage loadReviewImage(Long reviewId, String type, UserPrincipal currentUser) {
        if (type == null || type.isBlank()) {
            throw new BadRequestException("Image type must be one of: design, build, diff");
        }
        String normalizedType = type.trim().toLowerCase(Locale.ROOT);
        if (!normalizedType.equals("design") && !normalizedType.equals("build") && !normalizedType.equals("diff")) {
            throw new BadRequestException("Image type must be one of: design, build, diff");
        }

        DesignReview review = findReviewWithProjectOrThrow(reviewId);
        ProjectAccessPolicy.assertCanView(
                review.getProject(),
                currentUser,
                "You do not have permission to access images for this review"
        );

        String imagePath = switch (normalizedType) {
            case "design" -> review.getDesignImgPath();
            case "build" -> review.getBuildImgPath();
            case "diff" -> review.getDiffImgPath();
            default -> throw new BadRequestException("Image type must be one of: design, build, diff");
        };

        if (imagePath == null || imagePath.isBlank()) {
            throw new ResourceNotFoundException("Requested " + normalizedType + " image is not available for review " + reviewId);
        }

        return fileStorageService.loadImage(imagePath);
    }

    private DesignReview findReviewWithProjectOrThrow(Long reviewId) {
        return designReviewRepository.findWithProjectById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Design review not found with id: " + reviewId));
    }

    private String validateScreenName(String screenName) {
        if (screenName == null || screenName.trim().isEmpty()) {
            throw new BadRequestException("screenName is required");
        }
        String trimmed = screenName.trim();
        if (trimmed.length() > MAX_SCREEN_NAME_LENGTH) {
            throw new BadRequestException("screenName must not exceed " + MAX_SCREEN_NAME_LENGTH + " characters");
        }
        return trimmed;
    }
}
