CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    name VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'FAN')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE balls (
    id BIGSERIAL PRIMARY KEY,
    match_id VARCHAR(64) NOT NULL,
    seq BIGINT NOT NULL,
    cycle INTEGER NOT NULL,
    innings INTEGER NOT NULL,
    over_no INTEGER NOT NULL,
    legal_ball_no INTEGER NOT NULL,
    batter VARCHAR(100) NOT NULL,
    bowler VARCHAR(100) NOT NULL,
    runs_bat INTEGER NOT NULL,
    extra_type VARCHAR(20),
    extra_runs INTEGER NOT NULL,
    is_legal BOOLEAN NOT NULL,
    is_wicket BOOLEAN NOT NULL,
    wicket_type VARCHAR(30),
    commentary VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_balls_match_seq UNIQUE (match_id, seq),
    CONSTRAINT ck_balls_nonnegative CHECK (seq > 0 AND runs_bat >= 0 AND extra_runs >= 0)
);
CREATE INDEX ix_balls_match_seq ON balls (match_id, seq);
