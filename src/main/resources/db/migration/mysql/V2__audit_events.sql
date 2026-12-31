CREATE TABLE audit_events (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    created_at DATETIME(6)  NOT NULL,
    user_id    BIGINT       NULL,
    action     VARCHAR(40)  NOT NULL,
    detail     VARCHAR(500) NULL,
    ip_address VARCHAR(64)  NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB;
CREATE INDEX idx_audit_user ON audit_events (user_id, created_at);
