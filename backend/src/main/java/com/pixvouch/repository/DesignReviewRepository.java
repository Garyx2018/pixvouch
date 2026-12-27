package com.pixvouch.repository;

import com.pixvouch.entity.DesignReview;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DesignReviewRepository extends JpaRepository<DesignReview, Long> {

    @EntityGraph(attributePaths = {"project", "project.owner", "project.client"})
    Optional<DesignReview> findWithProjectById(Long id);

    @EntityGraph(attributePaths = {"project"})
    List<DesignReview> findByProjectIdOrderByCreatedAtDescIdDesc(Long projectId);

    @Query("""
            SELECT COALESCE(MAX(r.versionNumber), 0)
            FROM DesignReview r
            WHERE r.project.id = :projectId AND r.screenName = :screenName
            """)
    int findMaxVersionNumber(@Param("projectId") Long projectId, @Param("screenName") String screenName);
}
