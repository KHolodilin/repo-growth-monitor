-- Growth events matching NorthstarFixtureGenerator.growthEvents formulas.

INSERT INTO growth_event (
  repository_id, event_at, category, type, title, description, url, source, external_id
)
SELECT
  r.id,
  e.event_at,
  e.category,
  e.type,
  e.title,
  e.description,
  e.url,
  e.source,
  e.external_id
FROM demo_catalog c
JOIN repository r ON r.github_id = c.repo_github_id
CROSS JOIN LATERAL (
  SELECT * FROM (VALUES
    (
      (((SELECT base_date FROM demo_seed_config) - 28) + TIME '15:00') AT TIME ZONE 'UTC',
      'DISCOVERABILITY', 'README_SIGNIFICANTLY_CHANGED',
      'README significantly changed',
      'Seeded README refresh for ' || c.owner_login || '/' || c.repo_name,
      'https://github.com/' || c.owner_login || '/' || c.repo_name,
      'GITHUB',
      c.owner_login || ':' || c.repo_github_id || ':readme'
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 21) + TIME '15:00') AT TIME ZONE 'UTC',
      'DISCOVERABILITY', 'TOPICS_CHANGED',
      'Repository topics changed',
      array_to_string(c.topics, ', '),
      'https://github.com/' || c.owner_login || '/' || c.repo_name,
      'GITHUB',
      c.owner_login || ':' || c.repo_github_id || ':topics'
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 14) + TIME '15:00') AT TIME ZONE 'UTC',
      'RELEASE', 'RELEASE_PUBLISHED',
      'Release v1.' || (c.ordinal % 20) || '.0',
      'v1.' || (c.ordinal % 20) || '.0',
      'https://github.com/' || c.owner_login || '/' || c.repo_name
        || '/releases/tag/v1.' || (c.ordinal % 20) || '.0',
      'GITHUB',
      c.owner_login || ':' || c.repo_github_id || ':release:v1.' || (c.ordinal % 20) || '.0'
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 10) + TIME '15:00') AT TIME ZONE 'UTC',
      'COMMUNITY', 'EXTERNAL_PR_MERGED',
      'External pull request merged',
      'Improve ' || c.repo_name || ' docs',
      'https://github.com/' || c.owner_login || '/' || c.repo_name || '/pull/' || (10 + c.ordinal),
      'GITHUB',
      c.owner_login || ':' || c.repo_github_id || ':pr-merged'
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 7) + TIME '15:00') AT TIME ZONE 'UTC',
      'MILESTONE', 'STAR_MILESTONE',
      'Reached ' || demo_star_threshold(c.stars) || ' stars',
      NULL::text,
      'https://github.com/' || c.owner_login || '/' || c.repo_name,
      'SYSTEM',
      c.owner_login || ':' || c.repo_github_id || ':stars:' || demo_star_threshold(c.stars)
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 5) + TIME '15:00') AT TIME ZONE 'UTC',
      'PROMOTION', 'DEVTO_ARTICLE',
      'Dev.to: Introducing ' || c.repo_name,
      'Walkthrough of ' || c.repo_name || ' for operators',
      'https://dev.to/' || c.owner_login || '/' || c.repo_name,
      'MANUAL',
      c.owner_login || ':' || c.repo_github_id || ':devto'
    ),
    (
      (((SELECT base_date FROM demo_seed_config) - 2) + TIME '15:00') AT TIME ZONE 'UTC',
      'PROMOTION', 'REDDIT_POST',
      'Reddit: ' || c.repo_name || ' deep dive',
      'Community discussion for ' || c.repo_name,
      'https://reddit.com/r/programming/comments/' || c.owner_login || '-' || c.repo_name,
      'MANUAL',
      c.owner_login || ':' || c.repo_github_id || ':reddit'
    )
  ) AS base(event_at, category, type, title, description, url, source, external_id)
  UNION ALL
  SELECT
    (((SELECT base_date FROM demo_seed_config) - 1) + TIME '15:00') AT TIME ZONE 'UTC',
    'PROMOTION', 'HACKER_NEWS_POST',
    'HN: ' || c.repo_name,
    NULL::text,
    'https://news.ycombinator.com/item?id=' || c.owner_login || c.repo_github_id,
    'MANUAL',
    c.owner_login || ':' || c.repo_github_id || ':hn'
  WHERE c.ordinal % 2 = 0
) AS e(event_at, category, type, title, description, url, source, external_id)
ON CONFLICT DO NOTHING;
