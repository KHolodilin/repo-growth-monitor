CREATE TABLE badge (
  id bigserial PRIMARY KEY,
  public_id text NOT NULL,
  owner_id bigint NOT NULL,
  repository_id bigint,
  kit_id bigint,
  badge_type text NOT NULL,
  theme text NOT NULL DEFAULT 'LIGHT',
  period text NOT NULL DEFAULT '30d',
  config_json text NOT NULL,
  published boolean NOT NULL DEFAULT true,
  version bigint NOT NULL DEFAULT 0,
  load_count bigint NOT NULL DEFAULT 0,
  click_count bigint NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT badge_type_chk CHECK (badge_type IN (
    'PROFILE', 'REPOSITORY', 'PORTFOLIO_GROWTH', 'TOP_REPOSITORIES', 'VIEW_COUNTER'
  )),
  CONSTRAINT badge_theme_chk CHECK (theme IN ('LIGHT', 'DARK', 'AUTO')),
  CONSTRAINT badge_period_chk CHECK (period IN ('7d', '30d', '90d', 'all'))
);

CREATE UNIQUE INDEX uq_badge_public_id ON badge (public_id);
CREATE INDEX idx_badge_owner_list ON badge (owner_id, id DESC);
CREATE INDEX idx_badge_kit ON badge (kit_id) WHERE kit_id IS NOT NULL;
CREATE INDEX idx_badge_repository ON badge (repository_id) WHERE repository_id IS NOT NULL;

CREATE TABLE badge_kit (
  id bigserial PRIMARY KEY,
  public_id text NOT NULL,
  owner_id bigint NOT NULL,
  theme text NOT NULL DEFAULT 'LIGHT',
  period text NOT NULL DEFAULT '30d',
  config_json text NOT NULL,
  published boolean NOT NULL DEFAULT true,
  version bigint NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT badge_kit_theme_chk CHECK (theme IN ('LIGHT', 'DARK', 'AUTO')),
  CONSTRAINT badge_kit_period_chk CHECK (period IN ('7d', '30d', '90d', 'all'))
);

CREATE UNIQUE INDEX uq_badge_kit_public_id ON badge_kit (public_id);
CREATE INDEX idx_badge_kit_owner_list ON badge_kit (owner_id, id DESC);

CREATE TABLE badge_kit_block (
  kit_id bigint NOT NULL,
  badge_id bigint NOT NULL,
  sort_order int NOT NULL,
  enabled boolean NOT NULL DEFAULT true,
  PRIMARY KEY (kit_id, badge_id)
);

CREATE INDEX idx_badge_kit_block_order ON badge_kit_block (kit_id, sort_order);

CREATE TABLE badge_daily_stat (
  badge_id bigint NOT NULL,
  stat_date date NOT NULL,
  loads bigint NOT NULL DEFAULT 0,
  clicks bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (badge_id, stat_date)
);

CREATE INDEX idx_badge_daily_stat_range ON badge_daily_stat (badge_id, stat_date DESC);
