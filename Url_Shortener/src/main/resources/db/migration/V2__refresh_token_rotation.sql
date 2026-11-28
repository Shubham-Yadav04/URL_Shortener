BEGIN;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'refresh_token'
          AND column_name = 'token'
    ) AND NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'refresh_token'
          AND column_name = 'token_hash'
    ) THEN
        ALTER TABLE refresh_token RENAME COLUMN token TO token_hash;
    END IF;
END $$;

ALTER TABLE refresh_token
    ADD COLUMN IF NOT EXISTS family_id varchar(255);

ALTER TABLE refresh_token
    ADD COLUMN IF NOT EXISTS revoked_at timestamp with time zone;

COMMIT;
