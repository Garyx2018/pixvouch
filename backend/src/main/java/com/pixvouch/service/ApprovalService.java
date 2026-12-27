package com.pixvouch.service;

import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.ApproveReviewRequest;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.ConflictException;
import com.pixvouch.exception.ResourceNotFoundException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApprovalService {

    private final DesignReviewRepository designReviewRepository;
    private final FeedbackPinRepository feedbackPinRepository;
    private final ApprovalRepository approvalRepository;
    private final UserRepository userRepository;
    private final ProjectCacheService projectCacheService;

    public ApprovalService(
            DesignReviewRepository designReviewRepository,
            FeedbackPinRepository feedbackPinRepository,
            ApprovalRepository approvalRepository,
            UserRepository userRepository,
            ProjectCacheService projectCacheService
    ) {
        this.designReviewRepository = designReviewRepository;
        this.feedbackPinRepository = feedbackPinRepository;
        this.approvalRepository = approvalRepository;
        this.userRepository = userRepository;
        this.projectCacheService = projectCacheService;
    }

    @Transactional
    public ApprovalResponse approveReview(Long reviewId, ApproveReviewRequest request, UserPrincipal currentUser) {
        if (currentUser.getRole() == Role.DEVELOPER) {
            throw new AccessForbiddenException("Developers are not allowed to approve design reviews");
        }

        DesignReview review = designReviewRepository.findWithProjectById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Design review not found with id: " + reviewId));

        ProjectAccessPolicy.assertCanApprove(
                review.getProject(),
                currentUser,
                "Only a manager or the assigned client can approve this review"
        );

        if (review.getStatus() == ReviewStatus.APPROVED || approvalRepository.existsByReviewId(reviewId)) {
            throw new ConflictException("Design review has already been approved");
        }

        if (feedbackPinRepository.existsByReviewIdAndStatus(reviewId, PinStatus.OPEN)) {
            throw new ConflictException("Cannot approve review while open feedback pins remain");
        }

        User approver = userRepository.findById(currentUser.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found"));

        String normalizedNotes = (request != null && request.notes() != null && !request.notes().isBlank())
                ? request.notes().trim()
                : null;

        Approval approval = new Approval(review, approver, normalizedNotes);
        Approval savedApproval = approvalRepository.save(approval);

        review.setStatus(ReviewStatus.APPROVED);
        designReviewRepository.save(review);
        projectCacheService.evictProjectReviews(review.getProject().getId());

        return ApprovalResponse.from(savedApproval);
    }
}
