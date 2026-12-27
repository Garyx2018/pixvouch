package com.pixvouch.repository;

import com.pixvouch.entity.WeeklyReport;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WeeklyReportRepository extends JpaRepository<WeeklyReport, Long> {

    @EntityGraph(attributePaths = {"project", "project.owner", "project.client"})
    Optional<WeeklyReport> findWithProjectById(Long id);

    @EntityGraph(attributePaths = {"project"})
    List<WeeklyReport> findByProjectIdOrderByCreatedAtDescIdDesc(Long projectId);
}
