-- Mock-only login catalog (not product Liquibase). newcomer has sync_on_boot=false
-- so no app_user until first login. Passwords match historical mock-users.yml.
-- Canonical five mock logins always exist. DEMO_USER_COUNT adds ordinary gen-user-* rows
-- (system admin is not counted in USER_COUNT).

CREATE TABLE IF NOT EXISTS demo_mock_login (
  username text PRIMARY KEY,
  password text NOT NULL,
  display_name text NOT NULL,
  enabled boolean NOT NULL DEFAULT TRUE,
  github_id bigint NOT NULL,
  github_login text NOT NULL,
  legacy_issuer text,
  legacy_subject text,
  sync_on_boot boolean NOT NULL DEFAULT TRUE
);

INSERT INTO demo_mock_login (
  username, password, display_name, enabled, github_id, github_login,
  legacy_issuer, legacy_subject, sync_on_boot
) VALUES
  ('user', 'user', 'Mock User', TRUE, 99000001, 'user', 'mock', 'user', TRUE),
  ('admin', 'admin', 'Mock Admin', TRUE, 99000002, 'admin', 'mock', 'admin', TRUE),
  ('admin2', 'admin2', 'Mock Owner Admin', TRUE, 99000003, 'admin2', 'mock', 'admin2', TRUE),
  ('blocked', 'blocked', 'Mock Blocked', FALSE, 99000004, 'blocked', 'mock', 'blocked', TRUE),
  ('newcomer', 'newcomer', 'Mock Newcomer', TRUE, 99000099, 'newcomer', NULL, NULL, FALSE)
ON CONFLICT (username) DO UPDATE SET
  password = EXCLUDED.password,
  display_name = EXCLUDED.display_name,
  enabled = EXCLUDED.enabled,
  github_id = EXCLUDED.github_id,
  github_login = EXCLUDED.github_login,
  legacy_issuer = EXCLUDED.legacy_issuer,
  legacy_subject = EXCLUDED.legacy_subject,
  sync_on_boot = EXCLUDED.sync_on_boot;

-- generated preset: ordinary users beyond the five canonical logins.
-- When DEMO_USER_COUNT is omitted, choose deterministically in 2..5 via
-- demo_stable_hash(seed, 'user_count', 'all') % 4 + 2 (parity with owner/repo defaults).
DO $$
DECLARE
  cfg record;
  effective_users int;
BEGIN
  SELECT * INTO cfg FROM demo_seed_config;
  IF cfg.preset = 'generated' THEN
    effective_users := COALESCE(
      cfg.user_count,
      2 + (demo_stable_hash(cfg.seed, 'user_count', 'all') % 4)::int);
    IF effective_users < 0 THEN
      RAISE EXCEPTION 'DEMO_USER_COUNT must be >= 0';
    END IF;
    IF effective_users > 0 THEN
      INSERT INTO demo_mock_login (
        username, password, display_name, enabled, github_id, github_login,
        legacy_issuer, legacy_subject, sync_on_boot
      )
      SELECT
        'gen-user-' || lpad(g.i::text, 4, '0'),
        'gen-user-' || lpad(g.i::text, 4, '0'),
        'Generated User ' || g.i,
        TRUE,
        98000000 + g.i,
        'gen-user-' || lpad(g.i::text, 4, '0'),
        'mock',
        'gen-user-' || lpad(g.i::text, 4, '0'),
        TRUE
      FROM generate_series(1, effective_users) AS g(i)
      ON CONFLICT (username) DO UPDATE SET
        password = EXCLUDED.password,
        display_name = EXCLUDED.display_name,
        github_id = EXCLUDED.github_id,
        github_login = EXCLUDED.github_login;
    END IF;
  END IF;
END $$;
