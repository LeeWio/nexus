CREATE TABLE blog_fitness_measurement (
    measured_on DATE NOT NULL PRIMARY KEY,
    weight DECIMAL(8, 2),
    body_fat DECIMAL(5, 2),
    skeletal_muscle DECIMAL(8, 2),
    waist DECIMAL(8, 2),
    note VARCHAR(280) NOT NULL DEFAULT ''
);

CREATE TABLE blog_fitness_workout (
    scheduled_on DATE NOT NULL PRIMARY KEY,
    title VARCHAR(80) NOT NULL,
    state VARCHAR(16) NOT NULL,
    duration_minutes SMALLINT UNSIGNED,
    note VARCHAR(280) NOT NULL DEFAULT '',
    exercises JSON NOT NULL
);
