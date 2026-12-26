CREATE TABLE krikbuzz.interactive_budget (
    day date NOT NULL,
    workload text NOT NULL,
    requests int NOT NULL CHECK (requests > 0),
    PRIMARY KEY(day, workload)
);
