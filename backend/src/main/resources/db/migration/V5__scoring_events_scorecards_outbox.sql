-- Append-only ball event store. Rows are never updated or deleted: a mistake is corrected by an UNDO event.
-- seq_no is assigned by the server inside the match row lock, so offline devices never have to agree on it.
-- Non-delivery events (innings end, match end, penalty runs, undo) carry no players, hence the nullable columns
-- and the CHECK that deliveries must have them.
CREATE TABLE ball_events (
    id                BINARY(16)   NOT NULL,
    match_id          BINARY(16)   NOT NULL,
    client_event_uuid BINARY(16)   NOT NULL,
    seq_no            INT          NOT NULL,
    event_type        VARCHAR(20)  NOT NULL DEFAULT 'DELIVERY',
    target_event_uuid BINARY(16)   NULL,
    innings_no        SMALLINT     NOT NULL,
    over_no           INT          NOT NULL,
    ball_no           INT          NOT NULL,
    batting_team_id   BINARY(16)   NULL,
    striker_id        BINARY(16)   NULL,
    non_striker_id    BINARY(16)   NULL,
    bowler_id         BINARY(16)   NULL,
    runs_off_bat      SMALLINT     NOT NULL DEFAULT 0,
    extra_type        VARCHAR(16)  NULL,
    extra_runs        SMALLINT     NOT NULL DEFAULT 0,
    is_wicket         BOOLEAN      NOT NULL DEFAULT FALSE,
    wicket_type       VARCHAR(30)  NULL,
    dismissed_player_id BINARY(16) NULL,
    fielder_id        BINARY(16)   NULL,
    wagon_x           SMALLINT     NULL,
    wagon_y           SMALLINT     NULL,
    recorded_at_client DATETIME(6) NOT NULL,
    ingested_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_ball_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT fk_ball_team FOREIGN KEY (batting_team_id) REFERENCES tournament_teams (id),
    CONSTRAINT fk_ball_striker FOREIGN KEY (striker_id) REFERENCES players (id),
    CONSTRAINT fk_ball_nonstriker FOREIGN KEY (non_striker_id) REFERENCES players (id),
    CONSTRAINT fk_ball_bowler FOREIGN KEY (bowler_id) REFERENCES players (id),
    CONSTRAINT fk_ball_dismissed FOREIGN KEY (dismissed_player_id) REFERENCES players (id),
    CONSTRAINT fk_ball_fielder FOREIGN KEY (fielder_id) REFERENCES players (id),
    CONSTRAINT uq_ball_client UNIQUE (match_id, client_event_uuid),
    CONSTRAINT uq_ball_seq UNIQUE (match_id, seq_no),
    CONSTRAINT chk_ball_type CHECK (event_type IN ('DELIVERY','UNDO','PENALTY','INNINGS_END','MATCH_END')),
    CONSTRAINT chk_ball_innings CHECK (innings_no BETWEEN 1 AND 4),
    CONSTRAINT chk_ball_runs CHECK (runs_off_bat BETWEEN 0 AND 7),
    CONSTRAINT chk_ball_extra CHECK (extra_type IS NULL OR extra_type IN ('WIDE','NO_BALL','BYE','LEG_BYE','PENALTY')),
    CONSTRAINT chk_ball_undo CHECK ((event_type = 'UNDO') = (target_event_uuid IS NOT NULL)),
    CONSTRAINT chk_ball_delivery CHECK (event_type <> 'DELIVERY' OR
        (batting_team_id IS NOT NULL AND striker_id IS NOT NULL AND non_striker_id IS NOT NULL AND bowler_id IS NOT NULL)),
    INDEX idx_ball_match_seq (match_id, seq_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Read projection of the event stream: fans read this, never the events.
CREATE TABLE match_scorecards (
    match_id       BINARY(16)  NOT NULL,
    last_seq_no    INT         NOT NULL DEFAULT 0,
    scorecard_json JSON        NOT NULL,
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (match_id),
    CONSTRAINT fk_scorecard_match FOREIGN KEY (match_id) REFERENCES matches (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Transactional outbox: written in the same transaction as the change, drained by a worker (Phase 7).
CREATE TABLE outbox_events (
    id              BINARY(16)   NOT NULL,
    aggregate_type  VARCHAR(50)  NOT NULL,
    aggregate_id    BINARY(16)   NOT NULL,
    event_type      VARCHAR(80)  NOT NULL,
    payload         JSON         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    retry_count     INT          NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    last_error      TEXT         NULL,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING','PROCESSED','FAILED_DLQ')),
    -- MySQL has no partial indexes: this plain index serves the "PENDING and due" poll.
    INDEX idx_outbox_pending (status, next_attempt_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
