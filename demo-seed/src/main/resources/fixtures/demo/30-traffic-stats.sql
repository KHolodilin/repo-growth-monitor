-- Batch traffic, stats, contributors, referrers and paths for every catalog repo.

INSERT INTO traffic_daily (
  repository_id, traffic_date, views, unique_visitors, clones, unique_cloners
)
SELECT
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  demo_views(c.ordinal, d.day_index),
  GREATEST(1, demo_views(c.ordinal, d.day_index) * 2 / 5),
  demo_clones(c.ordinal, d.day_index),
  GREATEST(1, demo_clones(c.ordinal, d.day_index) * 2 / 3)
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
ON CONFLICT (repository_id, traffic_date) DO UPDATE SET
  views = EXCLUDED.views,
  unique_visitors = EXCLUDED.unique_visitors,
  clones = EXCLUDED.clones,
  unique_cloners = EXCLUDED.unique_cloners,
  updated_at = NOW();

INSERT INTO repository_daily_stats (
  repository_id, stat_date, stars, watchers, forks, open_issues, contributors
)
SELECT
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  GREATEST(1, c.stars - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)),
  GREATEST(1, c.watchers - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index) / 5),
  GREATEST(0, c.forks - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index) / 7),
  c.open_issues,
  GREATEST(1, c.watchers / 3)
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
ON CONFLICT (repository_id, stat_date) DO UPDATE SET
  stars = EXCLUDED.stars,
  watchers = EXCLUDED.watchers,
  forks = EXCLUDED.forks,
  open_issues = EXCLUDED.open_issues,
  contributors = EXCLUDED.contributors;

-- Contributor logins for owners that seed contributors (northstar, long-login, atlas-%3==1)
UPDATE repository_daily_stats s
SET
  contributors = demo_contributor_count(c.repo_github_id),
  contributor_logins_collected = TRUE
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
WHERE s.repository_id = r.id
  AND demo_seed_contributors(c.owner_login);

DELETE FROM repository_daily_contributor_login l
USING demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
WHERE l.repository_id = r.id
  AND demo_seed_contributors(c.owner_login);

INSERT INTO repository_daily_contributor_login (repository_id, stat_date, login)
SELECT
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  'contrib-' || n.n
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
CROSS JOIN LATERAL generate_series(1, demo_contributor_count(c.repo_github_id)) AS n(n)
WHERE demo_seed_contributors(c.owner_login);

INSERT INTO traffic_referrer_snapshot (
  repository_id, snapshot_date, snapshot_at, referrer, views, unique_visitors
)
SELECT
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '10:15') AT TIME ZONE 'UTC',
  ref.referrer,
  demo_referrer_views(c.ordinal, d.day_index, ref.idx),
  demo_referrer_uniques(c.ordinal, d.day_index, ref.idx)
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
CROSS JOIN (VALUES
  (0, 'github.com'),
  (1, 'google.com'),
  (2, 'chatgpt.com'),
  (3, 'reddit.com'),
  (4, 'Other')
) AS ref(idx, referrer)
ON CONFLICT (repository_id, snapshot_date, referrer) DO UPDATE SET
  snapshot_at = EXCLUDED.snapshot_at,
  views = EXCLUDED.views,
  unique_visitors = EXCLUDED.unique_visitors;

INSERT INTO traffic_path_snapshot (
  repository_id, snapshot_date, snapshot_at, path, title, views, unique_visitors, service_path
)
SELECT
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '10:15') AT TIME ZONE 'UTC',
  p.path,
  p.title,
  demo_path_views(c.ordinal, d.day_index, p.idx),
  demo_path_uniques(c.ordinal, d.day_index, p.idx),
  p.service_path
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
CROSS JOIN LATERAL (
  VALUES
    (0, '/' || c.owner_login || '/' || c.repo_name, c.repo_name, FALSE),
    (1, '/' || c.owner_login || '/' || c.repo_name || '/blob/main/README.md', 'README', FALSE),
    (2, '/' || c.owner_login || '/' || c.repo_name || '/issues', 'Issues', FALSE),
    (3, '/' || c.owner_login || '/' || c.repo_name || '/graphs/traffic', 'Traffic', TRUE)
) AS p(idx, path, title, service_path)
ON CONFLICT (repository_id, snapshot_date, path) DO UPDATE SET
  snapshot_at = EXCLUDED.snapshot_at,
  title = EXCLUDED.title,
  views = EXCLUDED.views,
  unique_visitors = EXCLUDED.unique_visitors,
  service_path = EXCLUDED.service_path;
