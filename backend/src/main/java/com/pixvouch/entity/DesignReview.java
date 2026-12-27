package com.pixvouch.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "design_reviews")
public class DesignReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(name = "screen_name", nullable = false, length = 150)
    private String screenName;

    @Column(name = "version_number", nullable = false)
    private Integer versionNumber = 1;

    @Column(name = "design_img_path", nullable = false, length = 500)
    private String designImgPath;

    @Column(name = "build_img_path", nullable = false, length = 500)
    private String buildImgPath;

    @Column(name = "diff_img_path", length = 500)
    private String diffImgPath;

    @Column(name = "match_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal matchScore = BigDecimal.ZERO.setScale(2);

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private ReviewStatus status = ReviewStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DesignReview() {
    }

    public DesignReview(
            Project project,
            String screenName,
            Integer versionNumber,
            String designImgPath,
            String buildImgPath,
            String diffImgPath,
            BigDecimal matchScore
    ) {
        this.project = project;
        this.screenName = screenName;
        this.versionNumber = versionNumber;
        this.designImgPath = designImgPath;
        this.buildImgPath = buildImgPath;
        this.diffImgPath = diffImgPath;
        this.matchScore = matchScore;
        this.status = ReviewStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        if (this.versionNumber == null) {
            this.versionNumber = 1;
        }
        if (this.matchScore == null) {
            this.matchScore = BigDecimal.ZERO.setScale(2);
        }
        if (this.status == null) {
            this.status = ReviewStatus.PENDING;
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Project getProject() {
        return project;
    }

    public void setProject(Project project) {
        this.project = project;
    }

    public String getScreenName() {
        return screenName;
    }

    public void setScreenName(String screenName) {
        this.screenName = screenName;
    }

    public Integer getVersionNumber() {
        return versionNumber;
    }

    public void setVersionNumber(Integer versionNumber) {
        this.versionNumber = versionNumber;
    }

    public String getDesignImgPath() {
        return designImgPath;
    }

    public void setDesignImgPath(String designImgPath) {
        this.designImgPath = designImgPath;
    }

    public String getBuildImgPath() {
        return buildImgPath;
    }

    public void setBuildImgPath(String buildImgPath) {
        this.buildImgPath = buildImgPath;
    }

    public String getDiffImgPath() {
        return diffImgPath;
    }

    public void setDiffImgPath(String diffImgPath) {
        this.diffImgPath = diffImgPath;
    }

    public BigDecimal getMatchScore() {
        return matchScore;
    }

    public void setMatchScore(BigDecimal matchScore) {
        this.matchScore = matchScore;
    }

    public ReviewStatus getStatus() {
        return status;
    }

    public void setStatus(ReviewStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
