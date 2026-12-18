ALTER TABLE sys_file
    ADD COLUMN music_details JSON NULL,
    ADD COLUMN music_cover_id BIGINT NULL,
    ADD COLUMN music_position INT NULL,
    ADD INDEX idx_music_position (music_position),
    ADD CONSTRAINT fk_music_cover FOREIGN KEY (music_cover_id) REFERENCES sys_file (id);
