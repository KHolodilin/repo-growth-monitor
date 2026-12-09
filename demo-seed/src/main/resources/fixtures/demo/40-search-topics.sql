-- Repository topics, search queries, topic watches and rank history.

DELETE FROM repository_topics t
USING demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
WHERE t.repository_id = r.id;

INSERT INTO repository_topics (repository_id, topic)
SELECT r.id, topic
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN LATERAL unnest(c.topics) AS topic;

UPDATE search_query sq
SET
  name = v.name,
  query = v.query,
  enabled = TRUE,
  result_limit = 50,
  updated_at = NOW()
FROM (
  SELECT r.id AS repository_id, q.name, q.query
  FROM demo_catalog c
  JOIN repository r ON r.github_id = c.repo_github_id
  CROSS JOIN LATERAL (
    VALUES
      ('Primary', c.topics[1] || ' ' || lower(c.language) || ' stars:>10'),
      ('Discovery', 'topic:' || c.topics[1] || ' language:' || c.language)
  ) AS q(name, query)
) v
WHERE sq.repository_id = v.repository_id
  AND lower(btrim(regexp_replace(sq.query, '\s+', ' ', 'g'))) =
      lower(btrim(regexp_replace(v.query, '\s+', ' ', 'g')));

INSERT INTO search_query (repository_id, name, query, enabled, result_limit)
SELECT v.repository_id, v.name, v.query, TRUE, 50
FROM (
  SELECT r.id AS repository_id, q.name, q.query
  FROM demo_catalog c
  JOIN repository r ON r.github_id = c.repo_github_id
  CROSS JOIN LATERAL (
    VALUES
      ('Primary', c.topics[1] || ' ' || lower(c.language) || ' stars:>10'),
      ('Discovery', 'topic:' || c.topics[1] || ' language:' || c.language)
  ) AS q(name, query)
) v
WHERE NOT EXISTS (
  SELECT 1 FROM search_query sq
  WHERE sq.repository_id = v.repository_id
    AND lower(btrim(regexp_replace(sq.query, '\s+', ' ', 'g'))) =
        lower(btrim(regexp_replace(v.query, '\s+', ' ', 'g')))
);

INSERT INTO topic_watch (repository_id, topic, language, result_limit)
SELECT r.id, t.topic, NULL, 50
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN LATERAL unnest(c.topics) AS t(topic)
WHERE NOT EXISTS (
  SELECT 1 FROM topic_watch tw
  WHERE tw.repository_id = r.id
    AND lower(tw.topic) = lower(t.topic)
    AND tw.language IS NULL
);

INSERT INTO topic_watch (repository_id, topic, language, result_limit)
SELECT r.id, t.topic, c.language, 50
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN LATERAL unnest(c.topics) AS t(topic)
WHERE NOT EXISTS (
  SELECT 1 FROM topic_watch tw
  WHERE tw.repository_id = r.id
    AND lower(tw.topic) = lower(t.topic)
    AND coalesce(lower(tw.language), '') = lower(c.language)
);

UPDATE topic_watch tw
SET enabled = TRUE, result_limit = 50, updated_at = NOW()
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
WHERE tw.repository_id = r.id;

INSERT INTO search_run (
  search_query_id, repository_id, business_date, status,
  started_at, completed_at, snapshot_at, total_count, tracked_repository_position,
  public_scope_verified
)
SELECT
  sq.id,
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  'SUCCESS',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  80 + c.ordinal * 7 + (CASE WHEN sq.name = 'Primary' THEN 0 ELSE 1 END) * 11,
  demo_rank(c.ordinal, d.day_index, CASE WHEN sq.name = 'Primary' THEN 0 ELSE 1 END),
  TRUE
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
JOIN search_query sq ON sq.repository_id = r.id
  AND sq.name IN ('Primary', 'Discovery')
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
ON CONFLICT (search_query_id, business_date) DO UPDATE SET
  status = 'SUCCESS',
  started_at = EXCLUDED.started_at,
  completed_at = EXCLUDED.completed_at,
  snapshot_at = EXCLUDED.snapshot_at,
  total_count = EXCLUDED.total_count,
  tracked_repository_position = EXCLUDED.tracked_repository_position,
  public_scope_verified = TRUE,
  error_code = NULL,
  error_message = NULL,
  updated_at = NOW();

INSERT INTO topic_run (
  topic_watch_id, repository_id, business_date, status,
  started_at, completed_at, snapshot_at, total_count, tracked_repository_position,
  public_scope_verified
)
SELECT
  tw.id,
  r.id,
  (SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index),
  'SUCCESS',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  ((SELECT base_date FROM demo_seed_config)
    - ((SELECT history_days FROM demo_seed_config) - 1 - d.day_index)
    + TIME '09:30') AT TIME ZONE 'UTC',
  80 + c.ordinal * 7 + (CASE WHEN tw.language IS NULL THEN 0 ELSE 1 END) * 11,
  demo_rank(c.ordinal, d.day_index, CASE WHEN tw.language IS NULL THEN 0 ELSE 1 END),
  TRUE
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
JOIN topic_watch tw ON tw.repository_id = r.id
CROSS JOIN generate_series(0, (SELECT history_days FROM demo_seed_config) - 1) AS d(day_index)
ON CONFLICT (topic_watch_id, business_date) DO UPDATE SET
  status = 'SUCCESS',
  started_at = EXCLUDED.started_at,
  completed_at = EXCLUDED.completed_at,
  snapshot_at = EXCLUDED.snapshot_at,
  total_count = EXCLUDED.total_count,
  tracked_repository_position = EXCLUDED.tracked_repository_position,
  public_scope_verified = TRUE,
  error_code = NULL,
  error_message = NULL,
  updated_at = NOW();
