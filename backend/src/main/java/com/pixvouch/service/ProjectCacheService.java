package com.pixvouch.service;

import com.pixvouch.config.CacheConfig;
import com.pixvouch.dto.ApprovalResponse;
import com.pixvouch.dto.ReviewSummaryResponse;
import com.pixvouch.dto.WeeklyReportResponse;
import com.pixvouch.entity.DesignReview;
import com.pixvouch.entity.PinStatus;
import com.pixvouch.repository.ApprovalRepository;
import com.pixvouch.repository.DesignReviewRepository;
import com.pixvouch.repository.FeedbackPinRepository;
import com.pixvouch.repository.WeeklyReportRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Holds read-heavy per-project aggregations behind Spring Cache annotations.
 * Callers MUST verify project-level RBAC before invoking cached getters so
 * unauthorized requests never observe cached data.
 */
@Service
public class ProjectCacheService {

    private final DesignReviewRepository designReviewRepository;
    private final FeedbackPinRepository feedbackPinRepository;
    private final ApprovalRepository approvalRepository;
    private final WeeklyReportRepository weeklyReportRepository;

    public ProjectCacheService(
            DesignReviewRepository designReviewRepository,
            FeedbackPinRepository feedbackPinRepository,
            ApprovalRepository approvalRepository,
            WeeklyReportRepository weeklyReportRepository
    ) {
        this.designReviewRepository = designReviewRepository;
        this.feedbackPinRepository = feedbackPinRepository;
        this.approvalRepository = approvalRepository;
        this.weeklyReportRepository = weeklyReportRepository;
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.PROJECT_REVIEWS_CACHE, key = "#projectId")
    public List<ReviewSummaryResponse> getProjectReviewSummaries(Long projectId) {
        List<DesignReview> reviews = designReviewRepository.findByProjectIdOrderByCreatedAtDescIdDesc(projectId);
        if (reviews.isEmpty()) {
            return List.of();
        }

        List<Long> reviewIds = reviews.stream().map(DesignReview::getId).toList();

        Map<Long, Long> openPinCounts = new HashMap<>();
        for (Object[] row : feedbackPinRepository.countByReviewIdInAndStatus(reviewIds, PinStatus.OPEN)) {
            openPinCounts.put((Long) row[0], (Long) row[1]);
        }

        Map<Long, ApprovalResponse> approvalsByReviewId = approvalRepository.findWithUserByReviewIdIn(reviewIds)
                .stream()
                .map(ApprovalResponse::from)
                .collect(Collectors.toMap(ApprovalResponse::reviewId, Function.identity()));

        return reviews.stream()
                .map(review -> ReviewSummaryResponse.from(
                        review,
                        openPinCounts.getOrDefault(review.getId(), 0L),
                        approvalsByReviewId.get(review.getId())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.WEEKLY_REPORTS_CACHE, key = "#projectId")
    public List<WeeklyReportResponse> getProjectWeeklyReports(Long projectId) {
        return weeklyReportRepository.findByProjectIdOrderByCreatedAtDescIdDesc(projectId)
                .stream()
                .map(report -> WeeklyReportResponse.from(report, null))
                .toList();
    }

    @CacheEvict(cacheNames = CacheConfig.PROJECT_REVIEWS_CACHE, key = "#projectId")
    public void evictProjectReviews(Long projectId) {
        // Evicted by Spring Cache interceptor
    }

    @CacheEvict(cacheNames = CacheConfig.WEEKLY_REPORTS_CACHE, key = "#projectId")
    public void evictWeeklyReports(Long projectId) {
        // Evicted by Spring Cache interceptor
    }
}
