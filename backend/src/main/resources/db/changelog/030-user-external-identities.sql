CREATE TABLE user_external_identity (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    provider TEXT NOT NULL,
    subject TEXT NOT NULL,
    github_id BIGINT,
    github_login TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_user_external_identity_provider_subject
    ON user_external_identity (provider, subject);

CREATE UNIQUE INDEX uq_user_external_identity_provider_github_id
    ON user_external_identity (provider, github_id)
    WHERE github_id IS NOT NULL;

CREATE INDEX idx_user_external_identity_user_id
    ON user_external_identity (user_id);
