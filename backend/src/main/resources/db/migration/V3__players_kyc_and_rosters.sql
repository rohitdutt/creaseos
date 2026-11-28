-- Global player registry, KYC documents and multi-tier rosters.
CREATE TABLE player_code_seq (
    year_no  INT    NOT NULL,
    last_val BIGINT NOT NULL,
    PRIMARY KEY (year_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE players (
    id                 BINARY(16)   NOT NULL,
    user_id            BINARY(16)   NOT NULL,
    player_code        VARCHAR(32)  NOT NULL,
    qr_token           BINARY(16)   NOT NULL,
    date_of_birth      DATE         NOT NULL,
    gender             VARCHAR(16)  NOT NULL,
    batting_style      VARCHAR(20)  NULL,
    bowling_style      VARCHAR(40)  NULL,
    wicket_keeper      BOOLEAN      NOT NULL DEFAULT FALSE,
    -- Raw Aadhaar is never stored. aadhaar_hmac is HMAC-SHA256 with a server-side pepper (same input, same hash),
    -- so one Aadhaar cannot be registered twice.
    aadhaar_last4      VARCHAR(4)   NULL,
    aadhaar_hmac       VARCHAR(64)  NULL,
    kyc_status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    kyc_reviewed_by    BINARY(16)   NULL,
    kyc_reviewed_at    DATETIME(6)  NULL,
    kyc_rejection_reason TEXT       NULL,
    photo_r2_key       VARCHAR(512) NULL,
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_player_user UNIQUE (user_id),
    CONSTRAINT uq_player_code UNIQUE (player_code),
    CONSTRAINT uq_player_qr UNIQUE (qr_token),
    CONSTRAINT uq_player_aadhaar UNIQUE (aadhaar_hmac),
    CONSTRAINT fk_player_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_player_reviewer FOREIGN KEY (kyc_reviewed_by) REFERENCES users (id),
    CONSTRAINT chk_player_gender CHECK (gender IN ('MALE','FEMALE','OTHER')),
    CONSTRAINT chk_player_bat CHECK (batting_style IS NULL OR batting_style IN ('RIGHT_HAND','LEFT_HAND')),
    CONSTRAINT chk_player_kyc CHECK (kyc_status IN ('PENDING','BASIC_VERIFIED','UNDER_REVIEW','VERIFIED','REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE player_documents (
    id               BINARY(16)   NOT NULL,
    player_id        BINARY(16)   NOT NULL,
    doc_type         VARCHAR(30)  NOT NULL,
    r2_object_key    VARCHAR(512) NOT NULL,
    mime_type        VARCHAR(100) NOT NULL,
    file_size_bytes  BIGINT       NOT NULL,
    sha256_checksum  VARCHAR(64)  NOT NULL,
    verified         BOOLEAN      NOT NULL DEFAULT FALSE,
    uploaded_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_doc_player FOREIGN KEY (player_id) REFERENCES players (id) ON DELETE CASCADE,
    CONSTRAINT chk_doc_type CHECK (doc_type IN ('SCHOOL_ID_CARD','SCHOOL_BONAFIDE','BIRTH_CERT','AADHAAR','TW3_BONE_TEST','TRANSFER_NOC')),
    INDEX idx_doc_player (player_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One active (SUBMITTED or APPROVED) roster row per player, season label, tier and age group.
-- Seasons are per organization, so the rule keys on the shared season label (e.g. '2026-27'), not the season row.
-- active_flag is NULL for REJECTED/TRANSFERRED rows, and MySQL allows many NULLs in a unique index.
CREATE TABLE org_rosters (
    id               BINARY(16)  NOT NULL,
    player_id        BINARY(16)  NOT NULL,
    member_org_id    BINARY(16)  NOT NULL,
    affiliation_tier VARCHAR(20) NOT NULL,
    season_id        BINARY(16)  NOT NULL,
    season_label     VARCHAR(32) NOT NULL,
    age_group        VARCHAR(16) NOT NULL,
    status           VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
    approved_by      BINARY(16)  NULL,
    version          BIGINT      NOT NULL DEFAULT 0,
    created_at       DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    active_flag      TINYINT GENERATED ALWAYS AS (IF(status IN ('SUBMITTED','APPROVED'), 1, NULL)) STORED,
    PRIMARY KEY (id),
    CONSTRAINT fk_roster_player FOREIGN KEY (player_id) REFERENCES players (id),
    CONSTRAINT fk_roster_org FOREIGN KEY (member_org_id) REFERENCES organizations (id),
    CONSTRAINT fk_roster_season FOREIGN KEY (season_id) REFERENCES seasons (id),
    CONSTRAINT fk_roster_approver FOREIGN KEY (approved_by) REFERENCES users (id),
    CONSTRAINT chk_roster_tier CHECK (affiliation_tier IN ('SCHOOL','CLUB','DIVISION_REP','STATE_REP')),
    CONSTRAINT chk_roster_age CHECK (age_group IN ('U12','U14','U16','U19','U23','SENIOR','OPEN','WOMEN_U19','WOMEN_SENIOR')),
    CONSTRAINT chk_roster_status CHECK (status IN ('SUBMITTED','APPROVED','REJECTED','TRANSFERRED')),
    CONSTRAINT uq_roster_active UNIQUE (player_id, season_label, affiliation_tier, age_group, active_flag),
    INDEX idx_roster_org_season (member_org_id, season_id, affiliation_tier, age_group)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
