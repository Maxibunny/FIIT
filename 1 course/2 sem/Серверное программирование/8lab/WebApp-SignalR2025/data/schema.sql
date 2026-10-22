PRAGMA foreign_keys = ON;

CREATE TABLE users (
    user_id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT UNIQUE NOT NULL,
    display_name TEXT NOT NULL,
    avatar_url TEXT,
    bio TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    is_active BOOLEAN DEFAULT 1 CHECK (is_active IN (0, 1))
);

CREATE TABLE auth (
    user_id INTEGER PRIMARY KEY REFERENCES users(user_id) ON DELETE CASCADE,
    password_hash TEXT NOT NULL,
    last_login DATETIME,
    reset_token TEXT,
    token_expiry DATETIME,
    username TEXT,
    normalized_username TEXT,
    email TEXT,
    normalized_email TEXT,
    email_confirmed BOOLEAN DEFAULT 0,
    security_stamp TEXT,
    concurrency_stamp TEXT,
    phone_number TEXT,
    phone_number_confirmed BOOLEAN DEFAULT 0,
    two_factor_enabled BOOLEAN DEFAULT 0,
    lockout_end TEXT,
    lockout_enabled BOOLEAN DEFAULT 0,
    access_failed_count INTEGER DEFAULT 0
);