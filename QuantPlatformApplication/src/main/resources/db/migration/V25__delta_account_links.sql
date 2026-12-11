CREATE TABLE delta_account_links (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    environment TEXT NOT NULL CHECK (environment IN ('testnet', 'production')),
    encrypted_api_key TEXT NOT NULL,
    encrypted_api_secret TEXT NOT NULL,
    PRIMARY KEY (user_id, environment)
);
