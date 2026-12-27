-- =============================================================================
-- Local Docker PostgreSQL Init Script: Pre-create Least-Privilege Runtime Role
-- Executed once when the PostgreSQL volume is initialized.
-- Flyway V1__init_schema.sql detects `sbh_app` and applies strict GRANT/REVOKE.
-- =============================================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sbh_app') THEN
        CREATE ROLE sbh_app
            LOGIN
            PASSWORD 'sbh_dev_app_pw'
            NOSUPERUSER
            NOCREATEDB
            NOCREATEROLE
            NOBYPASSRLS;
    END IF;
END;
$$;
