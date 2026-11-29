ALTER TABLE executor_skills
    ADD COLUMN sort_position INTEGER NOT NULL CHECK (sort_position >= 0),
    ADD UNIQUE (executor_id, sort_position);
