ALTER TABLE users
    ADD COLUMN failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN locked_until_utc TIMESTAMPTZ,
    ADD COLUMN merchant_name VARCHAR(150);

ALTER TABLE user_roles DROP CONSTRAINT IF EXISTS user_roles_role_check;
ALTER TABLE user_roles
    ADD CONSTRAINT chk_user_roles_valid
        CHECK (role IN ('ROLE_CUSTOMER', 'ROLE_MERCHANT', 'ROLE_ADMIN', 'ROLE_FRAUD_ANALYST'));

ALTER TABLE refresh_tokens
    ADD COLUMN family_id UUID NOT NULL DEFAULT '00000000-0000-0000-0000-000000000000'::uuid,
    ADD COLUMN replaced_by_token_id UUID;

CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);

ALTER TABLE auth_audit_logs
    ADD COLUMN details VARCHAR(255);
