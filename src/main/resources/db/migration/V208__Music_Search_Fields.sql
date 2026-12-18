-- Keep song searches independent of the size and contents of lyrics and waveforms.
ALTER TABLE sys_file ADD COLUMN music_search VARCHAR(602) NULL;
UPDATE sys_file
SET music_search = CONCAT_WS(CHAR(10),
    JSON_VALUE(music_details, '$.title'),
    JSON_VALUE(music_details, '$.artist'),
    JSON_VALUE(music_details, '$.album'))
WHERE music_details IS NOT NULL;
