CREATE INDEX ix_proposals_executor_created ON proposals (executor_id, created_at DESC, id);
