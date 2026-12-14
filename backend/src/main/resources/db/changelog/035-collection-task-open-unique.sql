-- Historical cancelled/failed rows keep identity; only one open task may occupy a key.
ALTER TABLE collection_task DROP CONSTRAINT collection_task_request_id_task_type_target_key_key;
CREATE UNIQUE INDEX collection_task_open_identity
  ON collection_task (request_id, task_type, target_key)
  WHERE state IN ('READY', 'ACCEPTED', 'RUNNING', 'RETRY');
