CREATE TABLE google_oauth_flows (
  state_hash VARCHAR(64) PRIMARY KEY,
  browser_hash VARCHAR(64) NOT NULL,
  oidc_nonce VARCHAR(64) NOT NULL,
  google_verifier VARCHAR(128) NOT NULL,
  frontend_challenge VARCHAR(64) NOT NULL,
  frontend_flow VARCHAR(64) NOT NULL,
  mode VARCHAR(10) NOT NULL,
  callback_used BOOLEAN NOT NULL DEFAULT FALSE,
  handoff_hash VARCHAR(64) UNIQUE,
  user_id VARCHAR(36) REFERENCES users(id),
  consumed BOOLEAN NOT NULL DEFAULT FALSE,
  expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX google_oauth_expiry_idx ON google_oauth_flows(expires_at);
