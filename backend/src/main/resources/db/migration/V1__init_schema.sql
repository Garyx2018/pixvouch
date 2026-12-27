-- V1__init_schema.sql (MySQL 8)

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(190) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_users_role CHECK (role IN ('DEVELOPER', 'MANAGER', 'CLIENT'))
) ENGINE=InnoDB;

CREATE TABLE projects (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    client_name VARCHAR(150) NOT NULL,
    owner_id BIGINT NOT NULL,
    client_id BIGINT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_projects_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'ARCHIVED')),
    CONSTRAINT fk_projects_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT fk_projects_client FOREIGN KEY (client_id) REFERENCES users(id),
    INDEX idx_projects_owner (owner_id),
    INDEX idx_projects_client (client_id)
) ENGINE=InnoDB;

CREATE TABLE design_reviews (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    screen_name VARCHAR(150) NOT NULL,
    version_number INT NOT NULL DEFAULT 1,
    design_img_path VARCHAR(500) NOT NULL,
    build_img_path VARCHAR(500) NOT NULL,
    diff_img_path VARCHAR(500) NULL,
    match_score DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_reviews_status CHECK (status IN ('PENDING', 'NEEDS_CHANGES', 'APPROVED')),
    CONSTRAINT fk_reviews_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
    INDEX idx_reviews_weekly (project_id, status, created_at),
    INDEX idx_reviews_screen_ver (project_id, screen_name, version_number)
) ENGINE=InnoDB;

CREATE TABLE feedback_pins (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    pos_x DECIMAL(5,2) NOT NULL,
    pos_y DECIMAL(5,2) NOT NULL,
    comment_text TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at TIMESTAMP NULL,
    CONSTRAINT chk_pins_status CHECK (status IN ('OPEN', 'RESOLVED')),
    CONSTRAINT chk_pins_x CHECK (pos_x >= 0.00 AND pos_x <= 100.00),
    CONSTRAINT chk_pins_y CHECK (pos_y >= 0.00 AND pos_y <= 100.00),
    CONSTRAINT fk_pins_review FOREIGN KEY (review_id) REFERENCES design_reviews(id) ON DELETE CASCADE,
    CONSTRAINT fk_pins_author FOREIGN KEY (author_id) REFERENCES users(id),
    INDEX idx_pins_review_status (review_id, status)
) ENGINE=InnoDB;

CREATE TABLE approvals (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT NOT NULL UNIQUE,
    approved_by BIGINT NOT NULL,
    notes TEXT NULL,
    approved_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_approvals_review FOREIGN KEY (review_id) REFERENCES design_reviews(id) ON DELETE CASCADE,
    CONSTRAINT fk_approvals_user FOREIGN KEY (approved_by) REFERENCES users(id)
) ENGINE=InnoDB;

CREATE TABLE weekly_reports (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    week_start DATE NOT NULL,
    week_end DATE NOT NULL,
    summary_text TEXT NOT NULL,
    pdf_path VARCHAR(500) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reports_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
    INDEX idx_reports_project_week (project_id, week_start)
) ENGINE=InnoDB;
