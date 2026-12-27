package com.pixvouch.repository;

import com.pixvouch.entity.FeedbackPin;
import com.pixvouch.entity.PinStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FeedbackPinRepository extends JpaRepository<FeedbackPin, Long> {

    @EntityGraph(attributePaths = {"author"})
    List<FeedbackPin> findByReviewIdOrderByCreatedAtAscIdAsc(Long reviewId);

    @EntityGraph(attributePaths = {"author", "review", "review.project", "review.project.owner", "review.project.client"})
    Optional<FeedbackPin> findWithReviewAndProjectById(Long id);

    long countByReviewIdAndStatus(Long reviewId, PinStatus status);

    boolean existsByReviewIdAndStatus(Long reviewId, PinStatus status);

    @Query("""
            SELECT p.review.id, COUNT(p.id)
            FROM FeedbackPin p
            WHERE p.review.id IN :reviewIds AND p.status = :status
            GROUP BY p.review.id
            """)
    List<Object[]> countByReviewIdInAndStatus(
            @Param("reviewIds") Collection<Long> reviewIds,
            @Param("status") PinStatus status
    );
}
