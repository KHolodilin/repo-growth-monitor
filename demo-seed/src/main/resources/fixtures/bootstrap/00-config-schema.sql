-- Session config table for demo fixtures (values inserted by the loader via bound params).
DROP TABLE IF EXISTS demo_seed_config;
CREATE TABLE demo_seed_config (
  preset text NOT NULL,
  seed bigint NOT NULL,
  user_count int,
  owner_count int,
  repository_count int,
  history_days int NOT NULL,
  base_date date NOT NULL
);
