CREATE TABLE push_subscriptions (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    match_id VARCHAR(64) NOT NULL,
    endpoint VARCHAR(2048) NOT NULL UNIQUE,
    p256dh VARCHAR(256) NOT NULL,
    auth_secret VARCHAR(256) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_push_subscriptions_match ON push_subscriptions(match_id);
CREATE INDEX ix_push_subscriptions_user ON push_subscriptions(user_id);
