package com.pixvouch.service;

import com.pixvouch.config.CacheConfig;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.entity.Approval;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.entity.Project;
import com.pixvouch.entity.ReviewStatus;
import com.pixvouch.entity.Role;
import com.pixvouch.entity.User;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.WeeklyReportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(classes = {CacheConfig.class, ProjectCacheService.class})
class ProjectCacheServiceTest {

    @Autowired
    private ProjectCacheService projectCacheService;

    @MockitoBean
    private DesignReviewRepository designReviewRepository;

    @MockitoBean
    private FeedbackPinRepository feedbackPinRepository;

    @MockitoBean
    private ApprovalRepository approvalRepository;

    @MockitoBean
    private WeeklyReportRepository weeklyReportRepository;

    @Test
    void getProjectReviewSummaries_cachesResultAndEvictsOnMutation() {
        User owner = new User("Dev", "dev@pixvouch.dev", "hash", Role.DEVELOPER);
        owner.setId(1L);
        User client = new User("Client", "client@acme.com", "hash", Role.CLIENT);
        client.setId(4L);
        Project project = new Project("Portal", "Acme", owner, client);
        project.setId(10L);

        DesignReview review = new DesignReview(project, "Home", 1, "d.png", "b.png", "diff.png", new BigDecimal("96.50"));
        review.setId(100L);
        review.setStatus(ReviewStatus.APPROVED);
        review.setCreatedAt(Instant.now());

        Approval approval = new Approval(review, client, "Approved");
        approval.setId(50L);
        approval.setApprovedAt(Instant.now());

        when(designReviewRepository.findByProjectIdOrderByCreatedAtDescIdDesc(10L)).thenReturn(List.of(review));
        when(feedbackPinRepository.countByReviewIdInAndStatus(List.of(100L), PinStatus.OPEN))
                .thenReturn(List.<Object[]>of(new Object[]{100L, 1L}));
        when(approvalRepository.findWithUserByReviewIdIn(List.of(100L))).thenReturn(List.of(approval));

        List<ReviewSummaryResponse> first = projectCacheService.getProjectReviewSummaries(10L);
        List<ReviewSummaryResponse> second = projectCacheService.getProjectReviewSummaries(10L);

        assertThat(first).hasSize(1);
        assertThat(second).hasSize(1);
        assertThat(first.getFirst().openPinCount()).isEqualTo(1L);
        assertThat(first.getFirst().approval().approvedByName()).isEqualTo("Client");
        verify(designReviewRepository, times(1)).findByProjectIdOrderByCreatedAtDescIdDesc(10L);

        projectCacheService.evictProjectReviews(10L);
        projectCacheService.getProjectReviewSummaries(10L);

        verify(designReviewRepository, times(2)).findByProjectIdOrderByCreatedAtDescIdDesc(10L);
    }
}
