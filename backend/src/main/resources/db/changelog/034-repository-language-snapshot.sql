CREATE TABLE repository_language_snapshot (
  id bigserial PRIMARY KEY,
  repository_id bigint NOT NULL REFERENCES repository (id) ON DELETE CASCADE,
  observation_id text NOT NULL,
  observed_at timestamptz NOT NULL,
  empty boolean NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (repository_id, observation_id)
);

CREATE INDEX idx_repository_language_snapshot_repo_observed
  ON repository_language_snapshot (repository_id, observed_at DESC);

CREATE TABLE repository_language_snapshot_item (
  snapshot_id bigint NOT NULL REFERENCES repository_language_snapshot (id) ON DELETE CASCADE,
  language text NOT NULL,
  bytes bigint NOT NULL CHECK (bytes >= 0),
  PRIMARY KEY (snapshot_id, language)
);

CREATE TABLE repository_language_state (
  repository_id bigint PRIMARY KEY REFERENCES repository (id) ON DELETE CASCADE,
  latest_success_snapshot_id bigint REFERENCES repository_language_snapshot (id),
  last_attempt_at timestamptz,
  last_success_at timestamptz,
  last_error_code text,
  last_error_message text
);

ALTER TABLE badge DROP CONSTRAINT badge_type_chk;
ALTER TABLE badge ADD CONSTRAINT badge_type_chk CHECK (badge_type IN (
  'PROFILE', 'REPOSITORY', 'PORTFOLIO_GROWTH', 'TOP_REPOSITORIES', 'VIEW_COUNTER', 'MOST_USED_LANGUAGES'
));