CREATE TABLE krikbuzz.chat_attempts (
    user_id UUID NOT NULL REFERENCES krikbuzz.users(id) ON DELETE CASCADE,
    request_id UUID NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (user_id, request_id)
);
CREATE INDEX chat_window ON krikbuzz.chat_attempts(user_id, attempted_at);

-- A room cursor independent of delivery locks ensures IDs follow chat commit order.
CREATE TABLE krikbuzz.chat_rooms (
    match_id TEXT PRIMARY KEY REFERENCES krikbuzz.match_streams(id) ON DELETE CASCADE,
    last_id BIGINT NOT NULL
);
CREATE TABLE krikbuzz.chat_messages (
    match_id TEXT NOT NULL REFERENCES krikbuzz.chat_rooms(match_id) ON DELETE CASCADE,
    id BIGINT NOT NULL,
    user_id UUID NOT NULL REFERENCES krikbuzz.users(id),
    request_id UUID NOT NULL,
    message TEXT NOT NULL CHECK (char_length(message) BETWEEN 1 AND 280),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (match_id, id),
    UNIQUE (user_id, request_id)
);
