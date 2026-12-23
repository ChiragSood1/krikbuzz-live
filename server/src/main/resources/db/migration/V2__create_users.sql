CREATE TABLE krikbuzz.users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(254) NOT NULL UNIQUE CHECK (email = lower(btrim(email))),
    name VARCHAR(60) NOT NULL CHECK (btrim(name) <> ''),
    password_hash TEXT NOT NULL,
    role VARCHAR(5) NOT NULL DEFAULT 'fan' CHECK (role IN ('fan', 'admin')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
