-- Platform-wide powers (top-level organisations, outbox dead letters). Deliberately separate from org roles: revoking a
-- SUPER_ADMIN membership does not remove a row here.
CREATE TABLE platform_admins (
    user_id    BINARY(16)  NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_platform_admin_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO platform_admins (user_id) SELECT DISTINCT user_id FROM org_memberships WHERE role = 'SUPER_ADMIN' AND status = 'ACTIVE';
