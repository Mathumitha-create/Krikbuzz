CREATE INDEX outbox_pending ON outbox_events(published,id);
CREATE INDEX ai_jobs_pending ON ai_jobs(status,retry_at);
CREATE INDEX summaries_pending ON innings_summaries(status,retry_at);
CREATE INDEX push_jobs_pending ON push_jobs(status);
