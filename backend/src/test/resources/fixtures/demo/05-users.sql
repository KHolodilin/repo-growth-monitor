-- Mock-only login catalog (not product Liquibase). newcomer has sync_on_boot=false
-- so no app_user until first login. Passwords match historical mock-users.yml.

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

-- generated preset may add extra ordinary users (beyond the five canonical logins).
DO $$
DECLARE
  cfg record;
  i int;
  uname text;
BEGIN
  SELECT * INTO cfg FROM demo_seed_config;
  IF cfg.preset = 'generated' AND cfg.user_count IS NOT NULL AND cfg.user_count > 0 THEN
    FOR i IN 1..cfg.user_count LOOP
      uname := 'gen-user-' || lpad(i::text, 4, '0');
      INSERT INTO demo_mock_login (
        username, password, display_name, enabled, github_id, github_login,
        legacy_issuer, legacy_subject, sync_on_boot
      ) VALUES (
        uname, uname, 'Generated User ' || i, TRUE,
        98000000 + i, uname, 'mock', uname, TRUE
      )
      ON CONFLICT (username) DO UPDATE SET
        password = EXCLUDED.password,
        display_name = EXCLUDED.display_name,
        github_id = EXCLUDED.github_id,
        github_login = EXCLUDED.github_login;
    END LOOP;
  END IF;
END $$;
