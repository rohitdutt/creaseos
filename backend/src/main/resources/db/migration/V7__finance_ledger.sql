-- Finance. Amounts are BIGINT paise. `transactions` is the payment/payout record (its status moves);
-- the immutable truth is the double-entry ledger: ledger_journals + ledger_entries are insert-only
-- (no update or delete path exists in the application; production DB users should not hold UPDATE/DELETE on them).

CREATE TABLE finance_settings (
    org_id              BINARY(16)  NOT NULL,
    gst_rate_bps        INT         NOT NULL DEFAULT 0,      -- 1800 = 18%
    gst_inclusive       BOOLEAN     NOT NULL DEFAULT FALSE,  -- displayed fee already includes GST
    tds_rate_bps        INT         NOT NULL DEFAULT 1000,   -- with PAN
    tds_no_pan_rate_bps INT         NOT NULL DEFAULT 2000,   -- without PAN
    tds_threshold_paise BIGINT      NOT NULL DEFAULT 3000000, -- per payee per financial year
    updated_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (org_id),
    CONSTRAINT fk_fs_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT chk_fs_rates CHECK (gst_rate_bps BETWEEN 0 AND 10000 AND tds_rate_bps BETWEEN 0 AND 10000
        AND tds_no_pan_rate_bps BETWEEN 0 AND 10000 AND tds_threshold_paise >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE fee_schedules (
    id            BINARY(16)  NOT NULL,
    org_id        BINARY(16)  NOT NULL,
    txn_type      VARCHAR(30) NOT NULL,
    tournament_id BINARY(16)  NULL,
    scope_key     VARCHAR(40) GENERATED ALWAYS AS (COALESCE(HEX(tournament_id), 'ORG')) STORED,
    amount_paise  BIGINT      NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT TRUE,
    PRIMARY KEY (id),
    CONSTRAINT fk_fee_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT fk_fee_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT uq_fee UNIQUE (org_id, txn_type, scope_key),
    CONSTRAINT chk_fee_amount CHECK (amount_paise > 0),
    CONSTRAINT chk_fee_type CHECK (txn_type IN ('CLUB_AFFILIATION','SCHOOL_ENTRY','PLAYER_REG','TOURNAMENT_ENTRY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE honorarium_rates (
    tournament_id BINARY(16)  NOT NULL,
    role          VARCHAR(30) NOT NULL,
    amount_paise  BIGINT      NOT NULL,
    PRIMARY KEY (tournament_id, role),
    CONSTRAINT fk_hr_tournament FOREIGN KEY (tournament_id) REFERENCES tournaments (id),
    CONSTRAINT chk_hr_role CHECK (role IN ('SCORER','UMPIRE','MATCH_REFEREE')),
    CONSTRAINT chk_hr_amount CHECK (amount_paise > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE payee_tax_profiles (
    user_id    BINARY(16)  NOT NULL,
    pan        VARCHAR(10) NOT NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_tax_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE transactions (
    id                  BINARY(16)   NOT NULL,
    org_id              BINARY(16)   NOT NULL,
    payer_user_id       BINARY(16)   NULL,
    payee_user_id       BINARY(16)   NULL,
    txn_type            VARCHAR(30)  NOT NULL,
    tournament_id       BINARY(16)   NULL,
    match_id            BINARY(16)   NULL,
    payee_role          VARCHAR(30)  NULL,
    base_paise          BIGINT       NOT NULL,
    gst_paise           BIGINT       NOT NULL DEFAULT 0,
    tds_paise           BIGINT       NOT NULL DEFAULT 0,
    amount_paise        BIGINT       NOT NULL,   -- payer pays this; for honorariums the gross
    currency            CHAR(3)      NOT NULL DEFAULT 'INR',
    idempotency_key     VARCHAR(128) NOT NULL,
    razorpay_order_id   VARCHAR(100) NULL,
    razorpay_payment_id VARCHAR(100) NULL,
    status              VARCHAR(20)  NOT NULL DEFAULT 'CREATED',
    occurred_at         DATETIME(6)  NOT NULL,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_txn_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT fk_txn_payer FOREIGN KEY (payer_user_id) REFERENCES users (id),
    CONSTRAINT fk_txn_payee FOREIGN KEY (payee_user_id) REFERENCES users (id),
    CONSTRAINT uq_txn_key UNIQUE (idempotency_key),
    CONSTRAINT uq_txn_order UNIQUE (razorpay_order_id),
    CONSTRAINT uq_txn_payment UNIQUE (razorpay_payment_id),
    CONSTRAINT chk_txn_type CHECK (txn_type IN ('CLUB_AFFILIATION','SCHOOL_ENTRY','PLAYER_REG','TOURNAMENT_ENTRY','DONATION','SPONSORSHIP','OFFICIAL_HONORARIUM')),
    CONSTRAINT chk_txn_status CHECK (status IN ('CREATED','PENDING','CAPTURED','FAILED','REFUNDED','PAID_OUT')),
    CONSTRAINT chk_txn_amount CHECK (amount_paise > 0 AND base_paise > 0 AND gst_paise >= 0 AND tds_paise >= 0),
    INDEX idx_txn_org (org_id, created_at),
    INDEX idx_txn_payee_fy (payee_user_id, org_id, txn_type, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ledger_accounts (
    id       BINARY(16)  NOT NULL,
    org_id   BINARY(16)  NOT NULL,
    code     VARCHAR(40) NOT NULL,
    name     VARCHAR(100) NOT NULL,
    type     VARCHAR(10) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_la_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT uq_la UNIQUE (org_id, code),
    CONSTRAINT chk_la_type CHECK (type IN ('ASSET','LIABILITY','INCOME','EXPENSE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ledger_journals (
    id                  BINARY(16)   NOT NULL,
    org_id              BINARY(16)   NOT NULL,
    idempotency_key     VARCHAR(160) NOT NULL,
    kind                VARCHAR(30)  NOT NULL,
    txn_id              BINARY(16)   NULL,
    reverses_journal_id BINARY(16)   NULL,
    memo                VARCHAR(255) NULL,
    posted_by           BINARY(16)   NULL,
    posted_at           DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_lj_org FOREIGN KEY (org_id) REFERENCES organizations (id),
    CONSTRAINT fk_lj_txn FOREIGN KEY (txn_id) REFERENCES transactions (id),
    CONSTRAINT fk_lj_rev FOREIGN KEY (reverses_journal_id) REFERENCES ledger_journals (id),
    CONSTRAINT uq_lj_key UNIQUE (idempotency_key),
    CONSTRAINT uq_lj_reverses UNIQUE (reverses_journal_id),
    INDEX idx_lj_org (org_id, posted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ledger_entries (
    id           BINARY(16) NOT NULL,
    journal_id   BINARY(16) NOT NULL,
    account_id   BINARY(16) NOT NULL,
    debit_paise  BIGINT     NOT NULL DEFAULT 0,
    credit_paise BIGINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_le_journal FOREIGN KEY (journal_id) REFERENCES ledger_journals (id),
    CONSTRAINT fk_le_account FOREIGN KEY (account_id) REFERENCES ledger_accounts (id),
    CONSTRAINT chk_le_one_side CHECK ((debit_paise > 0 AND credit_paise = 0) OR (credit_paise > 0 AND debit_paise = 0)),
    INDEX idx_le_journal (journal_id),
    INDEX idx_le_account (account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
