package com.pixvouch.service;

import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.ApproveReviewRequest;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.ConflictException;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.UserRepository;
import com.pixvouch.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {

    @Mock
    private DesignReviewRepository designReviewRepository;

    @Mock
    private FeedbackPinRepository feedbackPinRepository;

    @Mock
    private ApprovalRepository approvalRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProjectCacheService projectCacheService;

    @InjectMocks
    private ApprovalService approvalService;

    private User ownerDev;
    private User manager;
    private User assignedClient;
    private User otherClient;
    private Project project;

    private UserPrincipal ownerDevPrincipal;
    private UserPrincipal managerPrincipal;
    private UserPrincipal assignedClientPrincipal;
    private UserPrincipal otherClientPrincipal;

    @BeforeEach
    void setUp() {
        ownerDev = buildUser(1L, "Dev Owner", "dev1@pixvouch.dev", Role.DEVELOPER);
        manager = buildUser(3L, "Manager", "mgr@pixvouch.dev", Role.MANAGER);
        assignedClient = buildUser(4L, "Client One", "client1@acme.com", Role.CLIENT);
        otherClient = buildUser(5L, "Client Two", "client2@beta.com", Role.CLIENT);

        project = new Project("Checkout", "Acme", ownerDev, assignedClient);
        project.setId(10L);

        ownerDevPrincipal = UserPrincipal.from(ownerDev);
        managerPrincipal = UserPrincipal.from(manager);
        assignedClientPrincipal = UserPrincipal.from(assignedClient);
        otherClientPrincipal = UserPrincipal.from(otherClient);
    }

    @Test
    void approveReview_asAssignedClientWithNoOpenPins_createsApprovalAndLocksStatus() {
        DesignReview review = buildReview(100L, ReviewStatus.NEEDS_CHANGES);
        ApproveReviewRequest request = new ApproveReviewRequest("  Approved for production  ");

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(approvalRepository.existsByReviewId(100L)).thenReturn(false);
        when(feedbackPinRepository.existsByReviewIdAndStatus(100L, PinStatus.OPEN)).thenReturn(false);
        when(userRepository.findById(4L)).thenReturn(Optional.of(assignedClient));
        when(approvalRepository.save(any(Approval.class))).thenAnswer(invocation -> {
            Approval a = invocation.getArgument(0);
            a.setId(700L);
            a.setApprovedAt(Instant.now());
            return a;
        });

        ApprovalResponse response = approvalService.approveReview(100L, request, assignedClientPrincipal);

        assertThat(response.id()).isEqualTo(700L);
        assertThat(response.reviewId()).isEqualTo(100L);
        assertThat(response.approvedById()).isEqualTo(4L);
        assertThat(response.approvedByName()).isEqualTo("Client One");
        assertThat(response.notes()).isEqualTo("Approved for production");
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.APPROVED);
        verify(designReviewRepository).save(review);
    }

    @Test
    void approveReview_asManagerWithoutRequestBody_succeedsWithNullNotes() {
        DesignReview review = buildReview(100L, ReviewStatus.PENDING);

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(approvalRepository.existsByReviewId(100L)).thenReturn(false);
        when(feedbackPinRepository.existsByReviewIdAndStatus(100L, PinStatus.OPEN)).thenReturn(false);
        when(userRepository.findById(3L)).thenReturn(Optional.of(manager));
        when(approvalRepository.save(any(Approval.class))).thenAnswer(invocation -> {
            Approval a = invocation.getArgument(0);
            a.setId(701L);
            a.setApprovedAt(Instant.now());
            return a;
        });

        ApprovalResponse response = approvalService.approveReview(100L, null, managerPrincipal);

        assertThat(response.notes()).isNull();
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.APPROVED);
    }

    @Test
    void approveReview_whenOpenPinsExist_throwsConflictException() {
        DesignReview review = buildReview(100L, ReviewStatus.NEEDS_CHANGES);

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(approvalRepository.existsByReviewId(100L)).thenReturn(false);
        when(feedbackPinRepository.existsByReviewIdAndStatus(100L, PinStatus.OPEN)).thenReturn(true);

        assertThatThrownBy(() -> approvalService.approveReview(100L, null, assignedClientPrincipal))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("open feedback pins");

        verify(approvalRepository, never()).save(any());
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.NEEDS_CHANGES);
    }

    @Test
    void approveReview_whenAlreadyApproved_throwsConflictException() {
        DesignReview review = buildReview(100L, ReviewStatus.APPROVED);

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> approvalService.approveReview(100L, null, managerPrincipal))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been approved");

        verify(approvalRepository, never()).save(any());
    }

    @Test
    void approveReview_asDeveloper_throwsAccessForbidden() {
        assertThatThrownBy(() -> approvalService.approveReview(100L, null, ownerDevPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(approvalRepository, never()).save(any());
    }

    @Test
    void approveReview_asUnassignedClient_throwsAccessForbidden() {
        DesignReview review = buildReview(100L, ReviewStatus.PENDING);
        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> approvalService.approveReview(100L, null, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(approvalRepository, never()).save(any());
    }

    private User buildUser(Long id, String name, String email, Role role) {
        User u = new User(name, email, "$2a$10$hash", role);
        u.setId(id);
        return u;
    }

    private DesignReview buildReview(Long id, ReviewStatus status) {
        DesignReview r = new DesignReview(project, "Checkout", 1, "d.png", "b.png", "diff.png", new BigDecimal("99.00"));
        r.setId(id);
        r.setStatus(status);
        return r;
    }
}
