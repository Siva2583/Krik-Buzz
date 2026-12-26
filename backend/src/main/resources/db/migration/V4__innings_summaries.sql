CREATE TABLE innings_summaries (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(64) NOT NULL,
    cycle INTEGER NOT NULL,
    innings INTEGER NOT NULL,
    runs BIGINT NOT NULL,
    wickets INTEGER NOT NULL,
    legal_balls INTEGER NOT NULL,
    highlight_one VARCHAR(500) NOT NULL,
    highlight_two VARCHAR(500) NOT NULL,
    highlight_three VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_innings_summary UNIQUE (match_id, cycle, innings)
);
CREATE INDEX ix_innings_summaries_recent ON innings_summaries(match_id, cycle DESC, innings DESC);
