-- Admin RBAC for the /admin console (Snyk Apps OAuth login).
--
-- Minimal three-table model: roles, users, and the user_roles join. The only
-- role is 'admin:rw'. Emails are stored lowercased and compared case-insensitively
-- (Snyk may return mixed case), so 'Micah@x.com' and 'micah@x.com' are the same admin.
--
-- No admin is seeded here: the first ("bootstrap") admin is environment-specific
-- and is inserted directly against the database during initial setup. See the
-- "Admin console" section of the root README for the exact SQL, both for local
-- Postgres and for the Heroku Postgres addon. Once one admin exists, further
-- admins are managed from the console's Administrators tab.

CREATE TABLE roles (
    name        TEXT PRIMARY KEY,
    description TEXT
);

CREATE TABLE users (
    email         TEXT PRIMARY KEY,          -- lowercased
    snyk_user_id  TEXT,                       -- Snyk /rest/self data.id (nullable until first login)
    name          TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE user_roles (
    email     TEXT NOT NULL REFERENCES users(email) ON DELETE CASCADE,
    role_name TEXT NOT NULL REFERENCES roles(name)  ON DELETE CASCADE,
    PRIMARY KEY (email, role_name)
);
CREATE INDEX idx_user_roles_role ON user_roles (role_name);

-- Seed the one structural role. The bootstrap admin is NOT seeded here (see the
-- header comment) -- it is inserted per-environment during initial setup.
INSERT INTO roles (name, description) VALUES
    ('admin:rw', 'Full read/write access to the admin console');
