-- Personal membership tracking removed: only admin manages repository.tracking_enabled / Collect.
-- user_repository_membership remains for accessibility + credential binding.

DROP INDEX IF EXISTS user_repository_membership_user_tracked_idx;

ALTER TABLE user_repository_membership DROP COLUMN IF EXISTS tracking_enabled;
