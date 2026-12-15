-- Apply to an existing ViFarm database before starting the updated core service.
-- A new development database receives the same table from reset-schema.sql.
CREATE TABLE IF NOT EXISTS observation_ingest_issue (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  reported_source_id uuid,
  reported_zone_id uuid,
  message_id varchar(160),
  reason_code varchar(48) NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_observation_ingest_issue_source_time
  ON observation_ingest_issue(reported_source_id, received_at DESC);
