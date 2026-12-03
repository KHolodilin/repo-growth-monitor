-- Owner-admin assignments and owner-scoped GitHub access credentials (#252).
-- Additive only; existing vault refs without owner_id stay valid for migration/bootstrap.

CREATE TABLE owner_admin (
  user_id BIGINT NOT NULL,
  owner_id BIGINT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY (user_id, owner_id)
);
CREATE INDEX owner_admin_owner_idx ON owner_admin (owner_id);

ALTER TABLE github_credential ADD COLUMN IF NOT EXISTS owner_id BIGINT;
ALTER TABLE github_credential ADD COLUMN IF NOT EXISTS name VARCHAR(256);
ALTER TABLE github_credential ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE github_credential ADD COLUMN IF NOT EXISTS created_by_user_id BIGINT;

-- One active (non-revoked) credential per GitHub owner.
CREATE UNIQUE INDEX github_credential_one_active_owner
  ON github_credential (owner_id)
  WHERE owner_id IS NOT NULL AND NOT revoked;

CREATE TABLE owner_github_access_check (
  id UUID PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  credential_ref VARCHAR(128) NOT NULL,
  credential_version BIGINT NOT NULL,
  state VARCHAR(32) NOT NULL,
  result_code VARCHAR(64),
  summary TEXT,
  collection_task_id UUID,
  checked_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX owner_github_access_check_owner_idx
  ON owner_github_access_check (owner_id, created_at DESC);
CREATE INDEX owner_github_access_check_task_idx
  ON owner_github_access_check (collection_task_id)
  WHERE collection_task_id IS NOT NULL;
