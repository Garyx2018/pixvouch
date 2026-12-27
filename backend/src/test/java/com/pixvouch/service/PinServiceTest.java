package com.pixvouch.service;

import com.pixvouch.dto.CreatePinRequest;
import com.pixvouch.dto.FeedbackPinResponse;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.exception.AccessForbiddenException;
import com.pixvouch.exception.ConflictException;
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
class PinServiceTest {

    @Mock
    private DesignReviewRepository designReviewRepository;

    @Mock
    private FeedbackPinRepository feedbackPinRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProjectCacheService projectCacheService;

    @InjectMocks
    private PinService pinService;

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

        ownerDevPrincipal = UserPrincipal.from(ownerDev);
        otherDevPrincipal = UserPrincipal.from(otherDev);
        managerPrincipal = UserPrincipal.from(manager);
        assignedClientPrincipal = UserPrincipal.from(assignedClient);
        otherClientPrincipal = UserPrincipal.from(otherClient);
    }

    @Test
    void createPin_onPendingReview_createsPinAndTransitionsReviewToNeedsChanges() {
        DesignReview review = buildReview(100L, ReviewStatus.PENDING);
        CreatePinRequest request = new CreatePinRequest(new BigDecimal("25.5"), new BigDecimal("74.25"), "  Button misaligned  ");

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));
        when(userRepository.findById(4L)).thenReturn(Optional.of(assignedClient));
        when(feedbackPinRepository.save(any(FeedbackPin.class))).thenAnswer(invocation -> {
            FeedbackPin p = invocation.getArgument(0);
            p.setId(500L);
            p.setCreatedAt(Instant.now());
            return p;
        });

        FeedbackPinResponse response = pinService.createPin(100L, request, assignedClientPrincipal);

        assertThat(response.id()).isEqualTo(500L);
        assertThat(response.posX()).isEqualByComparingTo("25.50");
        assertThat(response.posY()).isEqualByComparingTo("74.25");
        assertThat(response.commentText()).isEqualTo("Button misaligned");
        assertThat(response.status()).isEqualTo(PinStatus.OPEN);
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.NEEDS_CHANGES);
        verify(designReviewRepository).save(review);
    }

    @Test
    void createPin_onApprovedReview_throwsConflictException() {
        DesignReview approvedReview = buildReview(100L, ReviewStatus.APPROVED);
        CreatePinRequest request = new CreatePinRequest(new BigDecimal("10.00"), new BigDecimal("20.00"), "Too late");

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(approvedReview));

        assertThatThrownBy(() -> pinService.createPin(100L, request, managerPrincipal))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("APPROVED");

        verify(feedbackPinRepository, never()).save(any());
    }

    @Test
    void createPin_byUnassignedClient_throwsAccessForbidden() {
        DesignReview review = buildReview(100L, ReviewStatus.PENDING);
        CreatePinRequest request = new CreatePinRequest(new BigDecimal("10.00"), new BigDecimal("20.00"), "Nope");

        when(designReviewRepository.findWithProjectById(100L)).thenReturn(Optional.of(review));

        assertThatThrownBy(() -> pinService.createPin(100L, request, otherClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(feedbackPinRepository, never()).save(any());
    }

    @Test
    void resolvePin_asOwningDeveloper_marksResolvedAndSetsResolvedAt() {
        DesignReview review = buildReview(100L, ReviewStatus.NEEDS_CHANGES);
        FeedbackPin pin = new FeedbackPin(review, assignedClient, new BigDecimal("10.00"), new BigDecimal("20.00"), "Fix spacing");
        pin.setId(500L);
        pin.setCreatedAt(Instant.parse("2026-12-27T07:00:00Z"));

        when(feedbackPinRepository.findWithReviewAndProjectById(500L)).thenReturn(Optional.of(pin));
        when(feedbackPinRepository.save(pin)).thenReturn(pin);

        FeedbackPinResponse response = pinService.resolvePin(500L, ownerDevPrincipal);

        assertThat(response.status()).isEqualTo(PinStatus.RESOLVED);
        assertThat(response.resolvedAt()).isNotNull();
        verify(feedbackPinRepository).save(pin);
    }

    @Test
    void resolvePin_asClient_throwsAccessForbidden() {
        assertThatThrownBy(() -> pinService.resolvePin(500L, assignedClientPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(feedbackPinRepository, never()).findWithReviewAndProjectById(any());
    }

    @Test
    void resolvePin_asNonOwningDeveloper_throwsAccessForbidden() {
        DesignReview review = buildReview(100L, ReviewStatus.NEEDS_CHANGES);
        FeedbackPin pin = new FeedbackPin(review, assignedClient, new BigDecimal("10.00"), new BigDecimal("20.00"), "Fix spacing");
        pin.setId(500L);

        when(feedbackPinRepository.findWithReviewAndProjectById(500L)).thenReturn(Optional.of(pin));

        assertThatThrownBy(() -> pinService.resolvePin(500L, otherDevPrincipal))
                .isInstanceOf(AccessForbiddenException.class);

        verify(feedbackPinRepository, never()).save(any());
    }

    private User buildUser(Long id, String name, String email, Role role) {
        User u = new User(name, email, "$2a$10$hash", role);
        u.setId(id);
        return u;
    }

    private DesignReview buildReview(Long id, ReviewStatus status) {
        DesignReview r = new DesignReview(project, "Checkout", 1, "d.png", "b.png", "diff.png", new BigDecimal("96.00"));
        r.setId(id);
        r.setStatus(status);
        return r;
    }
}
