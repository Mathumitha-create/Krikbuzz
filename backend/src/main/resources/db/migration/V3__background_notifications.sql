ALTER TABLE innings_summaries ADD COLUMN attempts INT NOT NULL DEFAULT 0;
ALTER TABLE innings_summaries ADD COLUMN retry_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL;
ALTER TABLE push_subscriptions ADD COLUMN endpoint_hash VARCHAR(64);
CREATE UNIQUE INDEX push_endpoint ON push_subscriptions(endpoint_hash);
CREATE TABLE push_jobs (id VARCHAR(36) PRIMARY KEY, subscription_id VARCHAR(36) NOT NULL REFERENCES push_subscriptions(id) ON DELETE CASCADE, match_id VARCHAR(50) NOT NULL, seq BIGINT NOT NULL, payload TEXT NOT NULL, status VARCHAR(20) NOT NULL, UNIQUE(subscription_id,match_id,seq));
