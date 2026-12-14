-- Publish and track every catalog repository (private repos stay unpublished).

UPDATE repository r
SET
  tracking_enabled = TRUE,
  account_accessible = TRUE,
  public_dashboard_enabled = NOT c.private_repo,
  public_traffic_enabled = NOT c.private_repo,
  public_stats_enabled = NOT c.private_repo,
  public_search_enabled = NOT c.private_repo,
  public_topics_enabled = NOT c.private_repo,
  public_growth_events_enabled = NOT c.private_repo,
  visibility_verified_at = NOW(),
  updated_at = NOW()
FROM demo_catalog c
WHERE r.github_id = c.repo_github_id;
