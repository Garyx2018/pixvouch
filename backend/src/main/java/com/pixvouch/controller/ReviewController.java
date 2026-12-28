package com.pixvouch.controller;

import com.pixvouch.config.OpenApiConfig;
import com.pixvouch.dto.ReviewDetailResponse;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.FileStorageService;
import com.pixvouch.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Design Reviews", description = "Upload design/build screenshots, run pixel-diff, and stream review images")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class ReviewController {

    private static final String IMAGE_CACHE_CONTROL = "private, max-age=3600";

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping(value = "/projects/{projectId}/reviews", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('DEVELOPER', 'MANAGER')")
    @Operation(summary = "Upload design and build images to create a versioned pixel-diff review", responses = {
            @ApiResponse(responseCode = "201", description = "Design review created with pixel-diff score and heatmap"),
            @ApiResponse(responseCode = "400", description = "Invalid image, dimension mismatch, or invalid parameters"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Project not found"),
            @ApiResponse(responseCode = "413", description = "Uploaded image exceeds maximum size limit")
    })
    public ResponseEntity<ReviewSummaryResponse> createReview(
            @PathVariable Long projectId,
            @Parameter(description = "Screen name (auto-increments version for same project + screen)")
            @RequestParam("screenName") String screenName,
            @Parameter(description = "Reference design image (PNG or JPEG, max 10 MB)")
            @RequestPart("designImage") MultipartFile designImage,
            @Parameter(description = "Implemented build screenshot (PNG or JPEG, max 10 MB, same dimensions)")
            @RequestPart("buildImage") MultipartFile buildImage,
            @Parameter(description = "Optional per-channel RGB delta threshold (0-255, default 10)")
            @RequestParam(value = "colorThreshold", required = false) Integer colorThreshold,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        ReviewSummaryResponse created = reviewService.createReview(
                projectId,
                screenName,
                designImage,
                buildImage,
                colorThreshold,
                currentUser
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping(value = "/projects/{projectId}/reviews/from-url", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('DEVELOPER', 'MANAGER')")
    @Operation(summary = "Capture a live website URL via headless Chromium and diff against an uploaded design image", responses = {
            @ApiResponse(responseCode = "201", description = "Live website captured and design review created"),
            @ApiResponse(responseCode = "400", description = "Unsafe/invalid URL, invalid image, or dimension mismatch"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Project not found"),
            @ApiResponse(responseCode = "503", description = "Capture disabled, busy, or target timed out")
    })
    public ResponseEntity<ReviewSummaryResponse> createReviewFromUrl(
            @PathVariable Long projectId,
            @Parameter(description = "Screen name (auto-increments version for same project + screen)")
            @RequestParam("screenName") String screenName,
            @Parameter(description = "Reference design image (PNG or JPEG, max 10 MB)")
            @RequestPart("designImage") MultipartFile designImage,
            @Parameter(description = "Public http/https website URL to capture via Playwright")
            @RequestParam("targetUrl") String targetUrl,
            @Parameter(description = "Optional capture viewport width in pixels (defaults to designImage width)")
            @RequestParam(value = "viewportWidth", required = false) Integer viewportWidth,
            @Parameter(description = "Optional capture viewport height in pixels (defaults to designImage height)")
            @RequestParam(value = "viewportHeight", required = false) Integer viewportHeight,
            @Parameter(description = "Optional per-channel RGB delta threshold (0-255, default 10)")
            @RequestParam(value = "colorThreshold", required = false) Integer colorThreshold,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        ReviewSummaryResponse created = reviewService.createReviewFromUrl(
                projectId,
                screenName,
                designImage,
                targetUrl,
                viewportWidth,
                viewportHeight,
                colorThreshold,
                currentUser
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/projects/{projectId}/reviews")
    @Operation(summary = "List design reviews for a project ordered by newest first", responses = {
            @ApiResponse(responseCode = "200", description = "Reviews retrieved"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public ResponseEntity<List<ReviewSummaryResponse>> listProjectReviews(
            @PathVariable Long projectId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.ok(reviewService.listProjectReviews(projectId, currentUser));
    }

    @GetMapping("/reviews/{reviewId}")
    @Operation(summary = "Get full review details including image URLs, ordered pins, and approval", responses = {
            @ApiResponse(responseCode = "200", description = "Review retrieved"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Review not found")
    })
    public ResponseEntity<ReviewDetailResponse> getReviewDetail(
            @PathVariable Long reviewId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.ok(reviewService.getReviewDetail(reviewId, currentUser));
    }

    @GetMapping("/reviews/{reviewId}/images/{type}")
    @Operation(summary = "Stream a review image (design, build, or diff)", responses = {
            @ApiResponse(responseCode = "200", description = "Image streamed with Content-Type and private Cache-Control"),
            @ApiResponse(responseCode = "400", description = "Invalid image type"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Review or image not found")
    })
    public ResponseEntity<Resource> streamReviewImage(
            @PathVariable Long reviewId,
            @Parameter(description = "Image type: design, build, or diff")
            @PathVariable String type,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        FileStorageService.LoadedImage loaded = reviewService.loadReviewImage(reviewId, type, currentUser);
        return ResponseEntity.ok()
                .contentType(loaded.mediaType())
                .header(HttpHeaders.CACHE_CONTROL, IMAGE_CACHE_CONTROL)
                .body(loaded.resource());
    }
}
