CREATE TABLE users (
    id            BINARY(16)   NOT NULL,
    phone         VARCHAR(15)  NOT NULL,
    email         VARCHAR(255) NULL,
    password_hash VARCHAR(255) NULL,
    full_name     VARCHAR(150) NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at DATETIME(6)  NULL,
    created_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_user_phone UNIQUE (phone),
    CONSTRAINT uq_user_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE org_memberships (
    id          BINARY(16)  NOT NULL,
    user_id     BINARY(16)  NOT NULL,
    org_id      BINARY(16)  NOT NULL,
    role        VARCHAR(30) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    assigned_by BINARY(16)  NULL,
    created_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_membership_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_org FOREIGN KEY (org_id) REFERENCES organizations (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_assigned_by FOREIGN KEY (assigned_by) REFERENCES users (id),
    CONSTRAINT uq_membership UNIQUE (user_id, org_id, role),
    CONSTRAINT chk_membership_role CHECK (role IN ('SUPER_ADMIN','ORG_ADMIN','CLUB_MANAGER','SCHOOL_COORDINATOR','SELECTOR','SCORER','UMPIRE','MATCH_REFEREE','COACH','PLAYER')),
    CONSTRAINT chk_membership_status CHECK (status IN ('ACTIVE','REVOKED')),
    INDEX idx_membership_user (user_id),
    INDEX idx_membership_org_role (org_id, role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
