package com.pixvouch.service;

import com.pixvouch.dto.CreatePinRequest;
import com.pixvouch.dto.FeedbackPinResponse;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.ConflictException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Service
public class PinService {

    private final DesignReviewRepository designReviewRepository;
    private final FeedbackPinRepository feedbackPinRepository;
    private final UserRepository userRepository;
    private final ProjectCacheService projectCacheService;

    public PinService(
            DesignReviewRepository designReviewRepository,
            FeedbackPinRepository feedbackPinRepository,
            UserRepository userRepository,
            ProjectCacheService projectCacheService
    ) {
        this.designReviewRepository = designReviewRepository;
        this.feedbackPinRepository = feedbackPinRepository;
        this.userRepository = userRepository;
        this.projectCacheService = projectCacheService;
    }

    @Transactional
    public FeedbackPinResponse createPin(Long reviewId, CreatePinRequest request, UserPrincipal currentUser) {
        DesignReview review = designReviewRepository.findWithProjectById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Design review not found with id: " + reviewId));

        ProjectAccessPolicy.assertCanView(
                review.getProject(),
                currentUser,
                "You do not have permission to add feedback pins to this review"
        );

        if (review.getStatus() == ReviewStatus.APPROVED) {
            throw new ConflictException("Cannot add feedback pins to an already APPROVED review");
        }

        User author = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));

        BigDecimal posX = request.posX().setScale(2, RoundingMode.HALF_UP);
        BigDecimal posY = request.posY().setScale(2, RoundingMode.HALF_UP);

        FeedbackPin pin = new FeedbackPin(review, author, posX, posY, request.commentText().trim());
        FeedbackPin savedPin = feedbackPinRepository.save(pin);

        if (review.getStatus() == ReviewStatus.PENDING) {
            review.setStatus(ReviewStatus.NEEDS_CHANGES);
            designReviewRepository.save(review);
        }

        projectCacheService.evictProjectReviews(review.getProject().getId());
        return FeedbackPinResponse.from(savedPin);
    }

    @Transactional
    public FeedbackPinResponse resolvePin(Long pinId, UserPrincipal currentUser) {
        if (currentUser.getRole() == Role.CLIENT) {
            throw new AccessForbiddenException("Clients are not allowed to resolve feedback pins");
        }

        FeedbackPin pin = feedbackPinRepository.findWithReviewAndProjectById(pinId)
                .orElseThrow(() -> new ResourceNotFoundException("Feedback pin not found with id: " + pinId));

        ProjectAccessPolicy.assertCanManage(
                pin.getReview().getProject(),
                currentUser,
                "Only the project owner or a manager can resolve feedback pins"
        );

        if (pin.getStatus() != PinStatus.RESOLVED) {
            pin.setStatus(PinStatus.RESOLVED);
            pin.setResolvedAt(Instant.now());
            pin = feedbackPinRepository.save(pin);
            projectCacheService.evictProjectReviews(pin.getReview().getProject().getId());
        }

        return FeedbackPinResponse.from(pin);
    }
}
