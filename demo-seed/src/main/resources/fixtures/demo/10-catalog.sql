-- Build demo_catalog for ui (71 repos) or generated (parametric) presets.

DO $$
DECLARE
  cfg record;
  ord int := 0;
  idx int;
  repo_idx int;
  owner_login text;
  owner_gid bigint;
  repo_gid bigint;
  repo_count int;
  topics text[];
  langs text[] := ARRAY['Java','Go','Python','TypeScript','Rust'];
  target_owners int;
  target_repos int;
  repos_left int;
  owners_left int;
  share int;
  okey text;
BEGIN
  SELECT * INTO cfg FROM demo_seed_config;

  IF cfg.preset = 'ui' THEN
    IF cfg.user_count IS NOT NULL OR cfg.owner_count IS NOT NULL OR cfg.repository_count IS NOT NULL THEN
      RAISE EXCEPTION 'ui preset rejects DEMO_USER_COUNT/OWNER_COUNT/REPOSITORY_COUNT; use generated';
    END IF;

    INSERT INTO demo_catalog VALUES
      (0, 90042, 'northstar', 91001, 'pulse-board', FALSE, 'Java', 240, 24, 20, 1,
        ARRAY['observability','dashboard','metrics']),
      (1, 90042, 'northstar', 91002, 'signal-router', FALSE, 'Java', 180, 18, 15, 2,
        ARRAY['kafka','routing','events']),
      (2, 90042, 'northstar', 91003, 'lake-ingest', FALSE, 'Python', 95, 9, 7, 3,
        ARRAY['etl','data','batch']),
      (3, 90042, 'northstar', 91004, 'edge-cache', FALSE, 'Go', 310, 31, 28, 4,
        ARRAY['cache','cdn','performance']),
      (4, 90042, 'northstar', 91005, 'trust-vault', TRUE, 'Java', 150, 15, 12, 2,
        ARRAY['security','secrets','vault']),
      (5, 90042, 'northstar', 91006, 'schema-forge', FALSE, 'TypeScript', 88, 8, 6, 1,
        ARRAY['schema','codegen','api']),
      (6, 90042, 'northstar', 91007, 'fleet-agent', FALSE, 'Go', 122, 12, 10, 2,
        ARRAY['agent','ops','fleet']),
      (7, 90042, 'northstar', 91008, 'chart-kit', FALSE, 'TypeScript', 64, 6, 5, 1,
        ARRAY['charts','kpi','ui']),
      (8, 90042, 'northstar', 91009, 'rank-engine', FALSE, 'Java', 205, 20, 17, 3,
        ARRAY['search','ranking','topics']),
      (9, 90042, 'northstar', 91010, 'audit-ledger', FALSE, 'Java', 73, 7, 5, 1,
        ARRAY['audit','ledger','compliance']),
      (10, 90042, 'northstar', 91011,
        'long-named-northstar-primary-leaderboard-fixture-repository-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
        FALSE, 'Java', 420, 42, 38, 4, ARRAY['truncation','layout','primary']),
      (11, 90042, 'northstar', 91012,
        'long-named-northstar-secondary-leaderboard-fixture-repository-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
        FALSE, 'TypeScript', 400, 40, 36, 3, ARRAY['truncation','layout','secondary']);
    ord := 12;

    FOR idx IN 0..9 LOOP
      INSERT INTO demo_catalog VALUES (
        ord, 91100, 'visual-truncation-owner-aaaaaaaaaaaaaaa',
        91101 + idx, demo_long_repo_name(idx), FALSE,
        langs[1 + (idx % 5)], 500 - idx * 17, 20 + idx, 15 + idx, idx % 4,
        demo_topic_bundle(idx)
      );
      ord := ord + 1;
    END LOOP;

    INSERT INTO demo_catalog VALUES
      (ord, 90050, 'orbit', 90051, 'beacon', FALSE, 'Go', 42, 4, 3, 1, ARRAY['ops','alerts']),
      (ord + 1, 90050, 'orbit', 90052, 'relay', FALSE, 'TypeScript', 28, 3, 2, 0, ARRAY['events','queue']),
      (ord + 2, 90060, 'quasar', 90061, 'nova', FALSE, 'Go', 42, 4, 3, 1, ARRAY['ops','alerts']),
      (ord + 3, 90060, 'quasar', 90062, 'pulse', FALSE, 'TypeScript', 28, 3, 2, 0, ARRAY['events','queue']);
    ord := ord + 4;

    repo_gid := 93001;
    FOR idx IN 0..29 LOOP
      owner_login := 'atlas-' || lpad((idx + 1)::text, 2, '0');
      owner_gid := 92001 + idx;
      repo_count := CASE WHEN idx % 2 = 0 THEN 2 ELSE 1 END;
      FOR repo_idx IN 0..repo_count - 1 LOOP
        topics := demo_topic_bundle(idx + repo_idx);
        INSERT INTO demo_catalog VALUES (
          ord, owner_gid, owner_login, repo_gid,
          CASE WHEN repo_idx = 0 THEN 'core' ELSE 'tools' END,
          FALSE, langs[1 + (idx % 5)],
          12 + idx * 3 + repo_idx * 5, 2 + idx % 7, 1 + idx % 5, idx % 4,
          topics
        );
        ord := ord + 1;
        repo_gid := repo_gid + 1;
      END LOOP;
    END LOOP;

    IF (SELECT count(*) FROM demo_catalog) <> 71 THEN
      RAISE EXCEPTION 'ui catalog expected 71 repos, got %', (SELECT count(*) FROM demo_catalog);
    END IF;

  ELSIF cfg.preset = 'generated' THEN
    target_owners := COALESCE(cfg.owner_count,
      2 + (demo_stable_hash(cfg.seed, 'owner_count', 'global') % 4)::int);
    target_repos := COALESCE(cfg.repository_count,
      GREATEST(target_owners, 2 + (demo_stable_hash(cfg.seed, 'repo_count', 'global') % 4)::int));
    IF target_repos < 1 THEN
      RAISE EXCEPTION 'DEMO_REPOSITORY_COUNT must be >= 1';
    END IF;
    IF target_owners < 1 THEN
      RAISE EXCEPTION 'DEMO_OWNER_COUNT must be >= 1';
    END IF;
    IF target_repos < target_owners THEN
      target_owners := target_repos;
    END IF;

    repos_left := target_repos;
    owners_left := target_owners;
    FOR idx IN 0..target_owners - 1 LOOP
      okey := 'owner-' || lpad((idx + 1)::text, 4, '0');
      owner_login := okey;
      owner_gid := 800000 + idx;
      IF idx = target_owners - 1 THEN
        share := repos_left;
      ELSE
        share := 1 + (demo_stable_hash(cfg.seed, 'repos_per_owner', okey)
          % GREATEST(1, (repos_left - (owners_left - 1))))::int;
        share := LEAST(share, repos_left - (owners_left - 1));
      END IF;
      FOR repo_idx IN 0..share - 1 LOOP
        INSERT INTO demo_catalog VALUES (
          ord, owner_gid, owner_login, 810000 + ord,
          'repo-' || lpad(repo_idx::text, 3, '0'),
          FALSE, langs[1 + ((idx + repo_idx) % 5)],
          10 + (demo_stable_hash(cfg.seed, 'stars', okey || ':' || repo_idx) % 500)::int,
          2 + (idx % 7), 1 + (idx % 5), idx % 4,
          demo_topic_bundle(idx + repo_idx)
        );
        ord := ord + 1;
      END LOOP;
      repos_left := repos_left - share;
      owners_left := owners_left - 1;
    END LOOP;

    IF (SELECT count(*) FROM demo_catalog) <> target_repos THEN
      RAISE EXCEPTION 'generated catalog expected % repos, got %',
        target_repos, (SELECT count(*) FROM demo_catalog);
    END IF;
  ELSE
    RAISE EXCEPTION 'Unknown DEMO_PRESET=% (expected ui|generated)', cfg.preset;
  END IF;
END $$;

-- Insert owners in Java-seed order so empty-DB serial ids stay UI-stable
-- (northstar=1 for E2E OWNER_ID / admin paths). Re-seed on non-empty DB keeps
-- existing ids via ON CONFLICT (github_id). Rename IT-inserted rows that already
-- hold the same lower(login) under a different github_id so uq_github_owner_login_ci
-- does not block the seed upsert (e.g. CollectOwnerScopeIT northstar/501).
UPDATE github_owner o
SET
  login = o.login || '-seed-dup-' || o.id,
  html_url = 'https://github.com/' || o.login || '-seed-dup-' || o.id,
  updated_at = NOW()
WHERE EXISTS (
  SELECT 1
  FROM (
    SELECT DISTINCT c.owner_github_id, c.owner_login
    FROM demo_catalog c
  ) d
  WHERE lower(d.owner_login) = lower(o.login)
    AND o.github_id IS DISTINCT FROM d.owner_github_id
);

INSERT INTO github_owner (github_id, login, owner_type, avatar_url, html_url)
SELECT
  o.owner_github_id,
  o.owner_login,
  'USER',
  'https://avatars.githubusercontent.com/u/' || o.owner_github_id || '?v=4',
  'https://github.com/' || o.owner_login
FROM (
  SELECT DISTINCT ON (c.owner_github_id)
    c.owner_github_id,
    c.owner_login
  FROM demo_catalog c
  ORDER BY c.owner_github_id, c.owner_login
) o
ORDER BY
  CASE
    WHEN o.owner_login = 'northstar' THEN 0
    WHEN o.owner_login = 'orbit' THEN 1
    WHEN o.owner_login = 'quasar' THEN 2
    WHEN o.owner_login = 'visual-truncation-owner-aaaaaaaaaaaaaaa' THEN 3
    ELSE 4
  END,
  o.owner_login
ON CONFLICT (github_id) DO UPDATE SET
  login = EXCLUDED.login,
  avatar_url = EXCLUDED.avatar_url,
  html_url = EXCLUDED.html_url,
  updated_at = NOW();

UPDATE repository r
SET
  name = r.name || '-seed-dup-' || r.id,
  full_name = split_part(r.full_name, '/', 1) || '/' || r.name || '-seed-dup-' || r.id,
  updated_at = NOW()
FROM demo_catalog c
JOIN github_owner o ON o.github_id = c.owner_github_id
WHERE r.owner_id = o.id
  AND lower(r.name) = lower(c.repo_name)
  AND r.github_id IS DISTINCT FROM c.repo_github_id
  AND EXISTS (SELECT 1 FROM repository x WHERE x.github_id = c.repo_github_id);

INSERT INTO repository (
  github_id, owner_id, name, full_name, description, visibility, default_branch,
  language, fork, archived, stars, watchers, forks, open_issues, contributors,
  tracking_enabled, account_accessible, github_created_at, github_updated_at,
  github_pushed_at, last_commit_at, enriched_at
)
SELECT
  c.repo_github_id,
  o.id,
  c.repo_name,
  c.owner_login || '/' || c.repo_name,
  'Deterministic mock repository ' || c.owner_login || '/' || c.repo_name || ' for RGM UI regression',
  CASE WHEN c.private_repo THEN 'PRIVATE' ELSE 'PUBLIC' END,
  'main',
  c.language,
  FALSE,
  FALSE,
  c.stars,
  c.watchers,
  c.forks,
  c.open_issues,
  GREATEST(1, c.watchers / 3),
  FALSE,
  TRUE,
  TIMESTAMPTZ '2024-01-15T10:00:00Z',
  TIMESTAMPTZ '2026-11-01T12:00:00Z',
  TIMESTAMPTZ '2026-11-01T08:00:00Z',
  TIMESTAMPTZ '2026-11-01T08:00:00Z',
  NOW()
FROM demo_catalog c
JOIN github_owner o ON o.github_id = c.owner_github_id
ON CONFLICT (github_id) DO UPDATE SET
  owner_id = EXCLUDED.owner_id,
  name = EXCLUDED.name,
  full_name = EXCLUDED.full_name,
  description = EXCLUDED.description,
  visibility = EXCLUDED.visibility,
  language = EXCLUDED.language,
  stars = EXCLUDED.stars,
  watchers = EXCLUDED.watchers,
  forks = EXCLUDED.forks,
  open_issues = EXCLUDED.open_issues,
  contributors = EXCLUDED.contributors,
  account_accessible = TRUE,
  github_updated_at = EXCLUDED.github_updated_at,
  github_pushed_at = EXCLUDED.github_pushed_at,
  last_commit_at = EXCLUDED.last_commit_at,
  enriched_at = EXCLUDED.enriched_at,
  updated_at = NOW();

UPDATE repository r
SET
  github_id = c.repo_github_id,
  description = 'Deterministic mock repository ' || c.owner_login || '/' || c.repo_name || ' for RGM UI regression',
  visibility = CASE WHEN c.private_repo THEN 'PRIVATE' ELSE 'PUBLIC' END,
  language = c.language,
  stars = c.stars,
  watchers = c.watchers,
  forks = c.forks,
  open_issues = c.open_issues,
  contributors = GREATEST(1, c.watchers / 3),
  account_accessible = TRUE,
  github_updated_at = TIMESTAMPTZ '2026-11-01T12:00:00Z',
  github_pushed_at = TIMESTAMPTZ '2026-11-01T08:00:00Z',
  last_commit_at = TIMESTAMPTZ '2026-11-01T08:00:00Z',
  enriched_at = NOW(),
  updated_at = NOW()
FROM demo_catalog c
JOIN github_owner o ON o.github_id = c.owner_github_id
WHERE r.owner_id = o.id
  AND lower(r.name) = lower(c.repo_name)
  AND r.github_id IS DISTINCT FROM c.repo_github_id
  AND NOT EXISTS (SELECT 1 FROM repository x WHERE x.github_id = c.repo_github_id);
