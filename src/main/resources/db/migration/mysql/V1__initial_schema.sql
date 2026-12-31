CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(255) NOT NULL,
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB;

CREATE TABLE wallets (
    id      BIGINT         NOT NULL AUTO_INCREMENT,
    user_id BIGINT         NOT NULL,
    balance DECIMAL(19, 2) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_wallets_user UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB;

CREATE TABLE transactions (
    id              BIGINT         NOT NULL AUTO_INCREMENT,
    from_user_id    BIGINT         NULL,
    to_user_id      BIGINT         NOT NULL,
    amount          DECIMAL(19, 2) NOT NULL,
    type            VARCHAR(16)    NOT NULL,
    idempotency_key VARCHAR(255)   NULL,
    created_at      DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_tx_from FOREIGN KEY (from_user_id) REFERENCES users (id),
    CONSTRAINT fk_tx_to FOREIGN KEY (to_user_id) REFERENCES users (id),
    -- A key is unique per sender, so two users can never collide on the same key.
    -- Deposits have no key (NULL), and NULLs never conflict.
    CONSTRAINT uk_tx_user_key UNIQUE (from_user_id, idempotency_key)
) ENGINE = InnoDB;
CREATE INDEX idx_tx_to_user ON transactions (to_user_id, created_at);
