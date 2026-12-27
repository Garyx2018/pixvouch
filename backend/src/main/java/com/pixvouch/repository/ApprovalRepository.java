package com.pixvouch.repository;

import com.pixvouch.entity.Approval;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApprovalRepository extends JpaRepository<Approval, Long> {

    boolean existsByReviewId(Long reviewId);

    @EntityGraph(attributePaths = {"approvedBy"})
    Optional<Approval> findWithUserByReviewId(Long reviewId);

    @EntityGraph(attributePaths = {"approvedBy", "review"})
    List<Approval> findWithUserByReviewIdIn(Collection<Long> reviewIds);

    @Query("""
            SELECT a
            FROM Approval a
            JOIN FETCH a.review r
            JOIN FETCH a.approvedBy
            WHERE r.project.id = :projectId
              AND a.approvedAt >= :startInclusive
              AND a.approvedAt < :endExclusive
            ORDER BY a.approvedAt ASC, a.id ASC
            """)
    List<Approval> findByProjectIdAndApprovedAtWindow(
            @Param("projectId") Long projectId,
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );
}
