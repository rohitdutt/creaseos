-- One row per team per locked match. Written when the match is locked, never edited:
-- standings are an aggregate over these rows, so they can always be recomputed and audited.
-- balls_faced / balls_bowled are already adjusted for NRR (an all-out innings counts the full quota).
CREATE TABLE match_team_stats (
    id            BINARY(16)    NOT NULL,
    match_id      BINARY(16)    NOT NULL,
    team_id       BINARY(16)    NOT NULL,
    result        VARCHAR(10)   NOT NULL,
    points        DECIMAL(4,1)  NOT NULL DEFAULT 0,
    runs_for      INT           NOT NULL DEFAULT 0,
    balls_faced   INT           NOT NULL DEFAULT 0,
    runs_against  INT           NOT NULL DEFAULT 0,
    balls_bowled  INT           NOT NULL DEFAULT 0,
    wickets_lost  INT           NOT NULL DEFAULT 0,
    wickets_taken INT           NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_mts_match FOREIGN KEY (match_id) REFERENCES matches (id),
    CONSTRAINT fk_mts_team FOREIGN KEY (team_id) REFERENCES tournament_teams (id),
    CONSTRAINT uq_mts UNIQUE (match_id, team_id),
    CONSTRAINT chk_mts_result CHECK (result IN ('WON','LOST','TIED','DRAW','NO_RESULT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
