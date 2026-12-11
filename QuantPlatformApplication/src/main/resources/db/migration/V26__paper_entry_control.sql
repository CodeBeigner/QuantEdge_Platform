CREATE TABLE paper_entry_control (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    allow_entries BOOLEAN NOT NULL
);
INSERT INTO paper_entry_control (id, allow_entries) VALUES (1, TRUE);
