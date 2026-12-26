CREATE TABLE predictions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    match_id VARCHAR(64) NOT NULL,
    cycle INTEGER NOT NULL,
    innings INTEGER NOT NULL,
    over_no INTEGER NOT NULL,
    bucket VARCHAR(16) NOT NULL CHECK (bucket IN ('ZERO_TO_FIVE','SIX_TO_TEN','ELEVEN_PLUS')),
    points INTEGER,
    scored BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_prediction_user_over UNIQUE (user_id, match_id, cycle, innings, over_no)
);
CREATE INDEX ix_predictions_leaderboard ON predictions(match_id, points, created_at);
CREATE TABLE chat_messages (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    match_id VARCHAR(64) NOT NULL,
    text VARCHAR(300) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_chat_match_created ON chat_messages(match_id, created_at DESC);
