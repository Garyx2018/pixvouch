package com.pixvouch.controller;

import com.pixvouch.config.OpenApiConfig;
import com.pixvouch.dto.CreatePinRequest;
import com.pixvouch.dto.FeedbackPinResponse;
import com.pixvouch.security.UserPrincipal;
import com.pixvouch.service.PinService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Feedback Pins", description = "Percentage-positioned QA feedback pins on design reviews")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class PinController {

    private final PinService pinService;

    public PinController(PinService pinService) {
        this.pinService = pinService;
    }

    @PostMapping("/reviews/{reviewId}/pins")
    @Operation(summary = "Add a feedback pin to a review (transitions PENDING to NEEDS_CHANGES)", responses = {
            @ApiResponse(responseCode = "201", description = "Feedback pin created"),
            @ApiResponse(responseCode = "400", description = "Validation error"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Review not found"),
            @ApiResponse(responseCode = "409", description = "Review is already APPROVED")
    })
    public ResponseEntity<FeedbackPinResponse> createPin(
            @PathVariable Long reviewId,
            @Valid @RequestBody CreatePinRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(pinService.createPin(reviewId, request, currentUser));
    }

    @PatchMapping("/pins/{pinId}/resolve")
    @PreAuthorize("hasAnyRole('DEVELOPER', 'MANAGER')")
    @Operation(summary = "Mark a feedback pin as RESOLVED (project owner DEVELOPER or MANAGER only)", responses = {
            @ApiResponse(responseCode = "200", description = "Feedback pin resolved"),
            @ApiResponse(responseCode = "401", description = "Unauthorized"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Feedback pin not found")
    })
    public ResponseEntity<FeedbackPinResponse> resolvePin(
            @PathVariable Long pinId,
            @AuthenticationPrincipal UserPrincipal currentUser
    ) {
        return ResponseEntity.ok(pinService.resolvePin(pinId, currentUser));
    }
}
