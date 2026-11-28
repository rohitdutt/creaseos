-- Organization hierarchy. MySQL has no ltree, so the tree is stored as:
--   parent_org_id (source of truth), org_closure (ancestor/descendant pairs, used for RBAC and subtree queries),
--   org_path (dot-separated codes, display and prefix filters only).
CREATE TABLE organizations (
    id            BINARY(16)    NOT NULL,
    code          VARCHAR(64)   NOT NULL,
    name          VARCHAR(200)  NOT NULL,
    org_type      VARCHAR(20)   NOT NULL,
    parent_org_id BINARY(16)    NULL,
    org_path      VARCHAR(1024) NOT NULL,
    city          VARCHAR(100)  NOT NULL,
    district      VARCHAR(100)  NULL,
    registration_no VARCHAR(100) NULL,
    logo_r2_key   VARCHAR(512)  NULL,
    status        VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    version       BIGINT        NOT NULL DEFAULT 0,
    created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_org_code UNIQUE (code),
    CONSTRAINT fk_org_parent FOREIGN KEY (parent_org_id) REFERENCES organizations (id) ON DELETE RESTRICT,
    CONSTRAINT chk_org_code CHECK (code REGEXP '^[a-z0-9_]+$'),
    CONSTRAINT chk_org_type CHECK (org_type IN ('STATE','DIVISION','DISTRICT','CLUB','ACADEMY','SCHOOL','COLLEGE','CORPORATE')),
    CONSTRAINT chk_org_status CHECK (status IN ('PENDING','ACTIVE','SUSPENDED')),
    INDEX idx_org_path (org_path(255)),
    INDEX idx_org_parent (parent_org_id),
    INDEX idx_org_type (org_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE org_closure (
    ancestor_id   BINARY(16) NOT NULL,
    descendant_id BINARY(16) NOT NULL,
    depth         INT        NOT NULL,
    PRIMARY KEY (ancestor_id, descendant_id),
    INDEX idx_closure_descendant (descendant_id, ancestor_id),
    CONSTRAINT fk_closure_anc FOREIGN KEY (ancestor_id) REFERENCES organizations (id) ON DELETE CASCADE,
    CONSTRAINT fk_closure_desc FOREIGN KEY (descendant_id) REFERENCES organizations (id) ON DELETE CASCADE,
    CONSTRAINT chk_closure_depth CHECK (depth >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE seasons (
    id              BINARY(16)  NOT NULL,
    org_id          BINARY(16)  NOT NULL,
    name            VARCHAR(32) NOT NULL,
    start_date      DATE        NOT NULL,
    end_date        DATE        NOT NULL,
    age_cutoff_date DATE        NOT NULL,
    is_active       BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT fk_season_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT uq_season_org_name UNIQUE (org_id, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
