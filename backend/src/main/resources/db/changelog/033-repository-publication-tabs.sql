ALTER TABLE repository
  ADD COLUMN public_stats_enabled boolean NOT NULL DEFAULT false,
  ADD COLUMN public_search_enabled boolean NOT NULL DEFAULT false,
  ADD COLUMN public_growth_events_enabled boolean NOT NULL DEFAULT false;

WITH affected_repositories AS (
  SELECT r.id, r.owner_id, r.archived, r.fork
  FROM repository r
  WHERE r.public_dashboard_enabled
    AND r.public_traffic_enabled
    AND NOT (r.public_referrers_enabled AND r.public_paths_enabled)
),
impacted AS (
  UPDATE badge b
  SET published = false,
      version = version + 1,
      updated_at = clock_timestamp()
  WHERE b.published
    AND (
      EXISTS (
        SELECT 1
        FROM jsonb_array_elements_text(
          COALESCE(b.config_json::jsonb -> 'metrics', '[]'::jsonb)
        ) metric(value)
        WHERE metric.value IN ('VIEWS','VISITORS','CLONES','UNIQUE_CLONERS')
      )
      OR b.config_json::jsonb ->> 'metric' IN ('VIEWS','VISITORS','CLONES','UNIQUE_CLONERS')
      OR b.config_json::jsonb ->> 'rankBy' IN ('VIEWS','VISITORS','CLONES','UNIQUE_CLONERS')
    )
    AND (
      (b.badge_type = 'REPOSITORY'
        AND EXISTS (
          SELECT 1 FROM affected_repositories ar WHERE ar.id = b.repository_id
        ))
      OR (b.badge_type IN ('PROFILE','PORTFOLIO_GROWTH')
        AND EXISTS (
          SELECT 1 FROM affected_repositories ar WHERE ar.owner_id = b.owner_id
        ))
      OR (b.badge_type = 'TOP_REPOSITORIES'
        AND EXISTS (
          SELECT 1
          FROM affected_repositories ar
          WHERE ar.owner_id = b.owner_id
            AND (
              (
                COALESCE(b.config_json::jsonb ->> 'selectionMode', 'AUTOMATIC') = 'MANUAL'
                AND (b.config_json::jsonb -> 'repositoryIds') @> to_jsonb(ARRAY[ar.id])
              )
              OR (
                COALESCE(b.config_json::jsonb ->> 'selectionMode', 'AUTOMATIC') = 'AUTOMATIC'
                AND (
                  NOT COALESCE((b.config_json::jsonb ->> 'excludeArchived')::boolean, true)
                  OR NOT ar.archived
                )
                AND (
                  NOT COALESCE((b.config_json::jsonb ->> 'excludeForks')::boolean, true)
                  OR NOT ar.fork
                )
              )
            )
        ))
    )
  RETURNING b.id, b.owner_id, b.repository_id, b.version
)
INSERT INTO publication_audit(
  actor_id, entity_type, entity_id, before_policy, after_policy, request_id
)
SELECT
  0,
  'BADGE',
  i.id,
  jsonb_build_object(
    'ownerId', i.owner_id,
    'repositoryId', i.repository_id,
    'published', true,
    'version', i.version - 1
  ),
  jsonb_build_object(
    'ownerId', i.owner_id,
    'repositoryId', i.repository_id,
    'published', false,
    'version', i.version,
    'reason', 'REPOSITORY_PUBLICATION_MIGRATION'
  ),
  'SYSTEM_MIGRATION'
FROM impacted i;

UPDATE repository r
SET public_stats_enabled = r.public_dashboard_enabled,
    public_search_enabled =
      r.public_dashboard_enabled
      AND EXISTS (
        SELECT 1 FROM search_query q
        WHERE q.repository_id = r.id AND q.public_enabled
      )
      AND NOT EXISTS (
        SELECT 1 FROM search_query q
        WHERE q.repository_id = r.id AND NOT q.public_enabled
      ),
    public_growth_events_enabled = r.public_dashboard_enabled,
    public_traffic_enabled =
      r.public_traffic_enabled
      AND r.public_referrers_enabled
      AND r.public_paths_enabled;

DROP TRIGGER query_publication_revision ON search_query;
DROP FUNCTION query_publication_revision();
DROP TRIGGER repository_publication_guard ON repository;
DROP FUNCTION repository_publication_guard();

ALTER TABLE repository
  DROP COLUMN public_referrers_enabled,
  DROP COLUMN public_paths_enabled;
ALTER TABLE search_query DROP COLUMN public_enabled;

CREATE FUNCTION repository_publication_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE owner_name text;
BEGIN
  IF OLD.owner_id<>NEW.owner_id OR OLD.name<>NEW.name THEN
    SELECT login INTO owner_name FROM github_owner WHERE id=OLD.owner_id;
    PERFORM retain_repository_alias(OLD.id,owner_name,OLD.name);
  END IF;
  IF ROW(
    OLD.public_dashboard_enabled,
    OLD.public_traffic_enabled,
    OLD.public_stats_enabled,
    OLD.public_search_enabled,
    OLD.public_topics_enabled,
    OLD.public_growth_events_enabled,
    OLD.visibility,
    OLD.visibility_verified_at,
    OLD.owner_id,
    OLD.name
  ) IS DISTINCT FROM ROW(
    NEW.public_dashboard_enabled,
    NEW.public_traffic_enabled,
    NEW.public_stats_enabled,
    NEW.public_search_enabled,
    NEW.public_topics_enabled,
    NEW.public_growth_events_enabled,
    NEW.visibility,
    NEW.visibility_verified_at,
    NEW.owner_id,
    NEW.name
  ) THEN
    NEW.publication_revision=OLD.publication_revision+1;
  END IF;
  SELECT login INTO owner_name FROM github_owner WHERE id=NEW.owner_id;
  NEW.full_name=owner_name||'/'||NEW.name;
  RETURN NEW;
END $$;

CREATE TRIGGER repository_publication_guard
BEFORE UPDATE ON repository
FOR EACH ROW EXECUTE FUNCTION repository_publication_guard();
