-- Retire snapshot lookups without letting the next orphan sweep erase existing media.
-- This flag affects scheduled cleanup only. Explicit deletion still checks live usage.
ALTER TABLE sys_file ADD COLUMN retain_on_cleanup BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE sys_file f
SET f.retain_on_cleanup = TRUE
WHERE f.is_deleted = FALSE AND EXISTS (
    SELECT 1 FROM blog_post_revision r
    WHERE LOCATE(f.file_name, r.content) > 0
       OR LOCATE(f.file_name, r.summary) > 0
       OR LOCATE(f.file_name, r.snapshot_json) > 0
       OR LOCATE(NULLIF(SUBSTRING_INDEX(REGEXP_REPLACE(f.thumbnail_url, '[?#].*$', ''), '/', -1), ''),
                 CONCAT_WS(CHAR(10), r.content, r.summary, r.snapshot_json)) > 0
);
