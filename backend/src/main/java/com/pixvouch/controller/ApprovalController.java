package com.pixvouch.controller;

import com.pixvouch.config.OpenApiConfig;
import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.ApproveReviewRequest;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.ApprovalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Approvals", description = "Immutable client/manager sign-off for design reviews")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class ApprovalController {

    private final ApprovalService approvalService;

    public ApprovalController(ApprovalService approvalService) {
        this.approvalService = approvalService;
    }

    @PostMapping("/reviews/{reviewId}/approve")
    @PreAuthorize("hasAnyRole('MANAGER', 'CLIENT')")
    @Operation(summary = "Approve and lock a design review (MANAGER or assigned CLIENT only)", responses = {
            @ApiResponse(responseCode = "201", description = "Design review approved and locked"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Review not found"),
            @ApiResponse(responseCode = "409", description = "Already approved or open feedback pins remain")
    })
    public ResponseEntity<ApprovalResponse> approveReview(
            @PathVariable Long reviewId,
            @Valid @RequestBody(required = false) ApproveReviewRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(approvalService.approveReview(reviewId, request, currentUser));
    }
}
