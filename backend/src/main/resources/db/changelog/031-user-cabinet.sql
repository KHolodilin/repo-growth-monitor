-- User-scoped personal cabinets (#254): PAT ownership, membership tracking, access checks.
-- Additive only; owner-scoped (#252) and legacy bootstrap refs stay unchanged.

ALTER TABLE github_credential ADD COLUMN IF NOT EXISTS user_id BIGINT;

-- One active (non-revoked) personal PAT per app user.
CREATE UNIQUE INDEX github_credential_one_active_user
  ON github_credential (user_id)
  WHERE user_id IS NOT NULL AND NOT revoked;

CREATE TABLE user_repository_membership (
  user_id            BIGINT NOT NULL,
  repository_id      BIGINT NOT NULL,
  tracking_enabled   BOOLEAN NOT NULL DEFAULT FALSE,
  credential_ref     VARCHAR(128) NOT NULL,
  account_accessible BOOLEAN NOT NULL DEFAULT TRUE,
  discovered_at      TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY (user_id, repository_id)
);

CREATE INDEX user_repository_membership_user_tracked_idx
  ON user_repository_membership (user_id)
  WHERE tracking_enabled;

CREATE INDEX user_repository_membership_repo_idx
  ON user_repository_membership (repository_id);

CREATE INDEX user_repository_membership_credential_idx
  ON user_repository_membership (credential_ref);

CREATE TABLE user_github_access_check (
  id UUID PRIMARY KEY,
  user_id BIGINT NOT NULL,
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
CREATE INDEX user_github_access_check_user_idx
  ON user_github_access_check (user_id, created_at DESC);
CREATE INDEX user_github_access_check_task_idx
  ON user_github_access_check (collection_task_id)
  WHERE collection_task_id IS NOT NULL;
