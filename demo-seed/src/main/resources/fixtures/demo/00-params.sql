-- Demo seed session parameters and deterministic helpers.
-- Expects a single-row table demo_seed_config (DDL: 00-config-schema.sql; row via loader
-- NamedParameterJdbcTemplate) with columns:
--   preset text, seed bigint, user_count int, owner_count int, repository_count int,
--   history_days int, base_date date
-- Loader fails fast if that table/row is missing.

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.tables
                 WHERE table_name = 'demo_seed_config' AND table_schema = 'pg_temp')
     AND NOT EXISTS (SELECT 1 FROM information_schema.tables
                     WHERE table_name = 'demo_seed_config' AND table_schema = current_schema()) THEN
    RAISE EXCEPTION 'demo_seed_config missing: loader must create it before 00-params.sql';
  END IF;
  IF (SELECT count(*) FROM demo_seed_config) <> 1 THEN
    RAISE EXCEPTION 'demo_seed_config must contain exactly one row';
  END IF;
END $$;

CREATE OR REPLACE FUNCTION demo_stable_hash(p_seed bigint, p_kind text, p_key text)
RETURNS bigint
LANGUAGE sql
IMMUTABLE
AS $$
  SELECT abs(('x' || substr(md5(p_seed::text || chr(31) || coalesce(p_kind, '') || chr(31) || coalesce(p_key, '')), 1, 16))::bit(64)::bigint);
$$;

CREATE OR REPLACE FUNCTION demo_views(p_ordinal int, p_day int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT 40 + p_ordinal * 19 + p_day * 3;
$$;

CREATE OR REPLACE FUNCTION demo_clones(p_ordinal int, p_day int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT 2 + p_ordinal + (p_day % 5);
$$;

CREATE OR REPLACE FUNCTION demo_referrer_views(p_ordinal int, p_day int, p_idx int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT GREATEST(1,
    CASE p_idx
      WHEN 0 THEN 40 + p_ordinal * 3
      WHEN 1 THEN 25 + p_ordinal * 2
      WHEN 2 THEN 10 + p_ordinal
      WHEN 3 THEN 5 + (p_ordinal % 5)
      ELSE 8 + p_ordinal
    END + p_day / 3);
$$;

CREATE OR REPLACE FUNCTION demo_referrer_uniques(p_ordinal int, p_day int, p_idx int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT GREATEST(1, LEAST(
    demo_referrer_views(p_ordinal, p_day, p_idx),
    CASE p_idx
      WHEN 0 THEN 20 + p_ordinal
      WHEN 1 THEN 12 + p_ordinal
      WHEN 2 THEN 6 + (p_ordinal % 4)
      WHEN 3 THEN 3
      ELSE 4
    END + p_day / 5));
$$;

CREATE OR REPLACE FUNCTION demo_path_views(p_ordinal int, p_day int, p_idx int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT GREATEST(1,
    CASE p_idx
      WHEN 0 THEN 50 + p_ordinal * 4
      WHEN 1 THEN 18 + p_ordinal
      WHEN 2 THEN 7 + p_ordinal
      ELSE 3
    END + p_day / 4);
$$;

CREATE OR REPLACE FUNCTION demo_path_uniques(p_ordinal int, p_day int, p_idx int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT GREATEST(1, LEAST(
    demo_path_views(p_ordinal, p_day, p_idx),
    CASE p_idx
      WHEN 0 THEN 22 + p_ordinal
      WHEN 1 THEN 10
      WHEN 2 THEN 5
      ELSE 2
    END + p_day / 6));
$$;

CREATE OR REPLACE FUNCTION demo_rank(p_ordinal int, p_day int, p_offset int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT LEAST(50, GREATEST(1, 35 - p_day + (p_ordinal % 6) + p_offset * 2));
$$;

CREATE OR REPLACE FUNCTION demo_star_threshold(p_stars int)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE WHEN p_stars >= 100 THEN 100 WHEN p_stars >= 50 THEN 50 ELSE 10 END;
$$;

CREATE OR REPLACE FUNCTION demo_contributor_count(p_github_id bigint)
RETURNS int LANGUAGE sql IMMUTABLE AS $$
  SELECT 1 + (p_github_id % 20)::int;
$$;

CREATE OR REPLACE FUNCTION demo_seed_contributors(p_owner_login text)
RETURNS boolean LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE
    WHEN p_owner_login IN ('northstar', 'visual-truncation-owner-aaaaaaaaaaaaaaa') THEN TRUE
    WHEN p_owner_login LIKE 'atlas-%' THEN (substring(p_owner_login FROM 7)::int % 3) = 1
    ELSE FALSE
  END;
$$;


CREATE OR REPLACE FUNCTION demo_topic_bundle(p_index int)
RETURNS text[] LANGUAGE sql IMMUTABLE AS $$
  SELECT CASE (p_index % 10)
    WHEN 0 THEN ARRAY['observability','metrics','ops']
    WHEN 1 THEN ARRAY['data','etl','pipeline']
    WHEN 2 THEN ARRAY['cache','cdn','edge']
    WHEN 3 THEN ARRAY['security','secrets','iam']
    WHEN 4 THEN ARRAY['charts','kpi','ui']
    WHEN 5 THEN ARRAY['search','ranking','index']
    WHEN 6 THEN ARRAY['agent','fleet','runtime']
    WHEN 7 THEN ARRAY['schema','codegen','api']
    WHEN 8 THEN ARRAY['audit','ledger','compliance']
    ELSE ARRAY['messaging','events','queue']
  END;
$$;

CREATE OR REPLACE FUNCTION demo_long_repo_name(p_index int)
RETURNS text LANGUAGE sql IMMUTABLE AS $$
  SELECT prefix || repeat(CASE WHEN p_index % 2 = 0 THEN 'x' ELSE 'y' END, 100 - length(prefix))
  FROM (SELECT 'visual-truncation-repo-' || lpad(p_index::text, 2, '0') || '-' AS prefix) s;
$$;

-- Working catalog of repositories for this seed run (dropped/recreated each load).
DROP TABLE IF EXISTS demo_catalog;
CREATE TEMP TABLE demo_catalog (
  ordinal int NOT NULL,
  owner_github_id bigint NOT NULL,
  owner_login text NOT NULL,
  repo_github_id bigint NOT NULL PRIMARY KEY,
  repo_name text NOT NULL,
  private_repo boolean NOT NULL,
  language text NOT NULL,
  stars int NOT NULL,
  watchers int NOT NULL,
  forks int NOT NULL,
  open_issues int NOT NULL,
  topics text[] NOT NULL
);
