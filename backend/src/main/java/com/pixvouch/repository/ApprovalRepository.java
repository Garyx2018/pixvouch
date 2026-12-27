package com.pixvouch.repository;

import com.pixvouch.entity.Approval;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ApprovalRepository extends JpaRepository<Approval, Long> {

    boolean existsByReviewId(Long reviewId);

    @EntityGraph(attributePaths = {"approvedBy"})
    Optional<Approval> findWithUserByReviewId(Long reviewId);

    @EntityGraph(attributePaths = {"approvedBy", "review"})
    List<Approval> findWithUserByReviewIdIn(Collection<Long> reviewIds);
}
