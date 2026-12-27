-- =============================================================================
-- Smart Boarding House - Flyway Initial Schema Migration (V1)
-- Target Engine : PostgreSQL 16.x
-- Managed By    : Flyway 12.4.0 (Hibernate 7.4.15.Final ddl-auto = validate)
-- Rules Covered : BR-01..BR-38, MR-01..MR-12, ARCH-01..ARCH-10
-- Architecture  : 10 Business Bounded Contexts + 1 Technical Media Module (43 Tables)
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- =============================================================================
-- 1. IDENTITY MODULE (3 tables: users, refresh_token_families, refresh_tokens)
-- =============================================================================

CREATE TABLE users (
    id                      UUID            PRIMARY KEY,
    login_identifier        VARCHAR(150)    NOT NULL,
    password_hash           VARCHAR(255)    NOT NULL,
    system_role             VARCHAR(20)     NOT NULL,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    is_demo                 BOOLEAN         NOT NULL DEFAULT FALSE,
    failed_login_attempts   SMALLINT        NOT NULL DEFAULT 0,
    locked_until            TIMESTAMPTZ,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_users_id_demo UNIQUE (id, is_demo),
    CONSTRAINT chk_users_role CHECK (system_role IN ('LANDLORD', 'TENANT')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT chk_users_failed_attempts CHECK (failed_login_attempts >= 0)
);

CREATE UNIQUE INDEX uq_users_login_lower ON users (LOWER(login_identifier));

CREATE TABLE refresh_token_families (
    id                      UUID            PRIMARY KEY,
    user_id                 UUID            NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_status           VARCHAR(32)     NOT NULL DEFAULT 'ACTIVE',
    device_fingerprint      VARCHAR(255),
    revoked_at              TIMESTAMPTZ,
    revoke_reason           VARCHAR(64),
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_rtf_status CHECK (family_status IN (
        'ACTIVE', 'REVOKED_LOGOUT', 'REVOKED_REUSE_DETECTED', 'EXPIRED'
    ))
);

CREATE INDEX idx_rtf_user_status ON refresh_token_families (user_id, family_status);

CREATE TABLE refresh_tokens (
    id                  UUID            PRIMARY KEY,
    family_id           UUID            NOT NULL REFERENCES refresh_token_families (id) ON DELETE CASCADE,
    user_id             UUID            NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_sha256        CHAR(64)        NOT NULL UNIQUE,
    parent_token_id     UUID            REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    used_at             TIMESTAMPTZ,
    expires_at          TIMESTAMPTZ     NOT NULL,
    revoked_at          TIMESTAMPTZ,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_rt_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_user_active ON refresh_tokens (user_id, expires_at) WHERE revoked_at IS NULL;

-- =============================================================================
-- 2. PROPERTY MODULE (4 tables: landlords, boarding_houses, rooms, meters)
--    Note: Created right after identity so landlords(id, is_demo) can anchor
--    every multi-tenant + demo-isolated Composite Foreign Key across modules.
-- =============================================================================

CREATE TABLE landlords (
    id                      UUID            PRIMARY KEY,
    user_id                 UUID            NOT NULL UNIQUE,
    display_name            VARCHAR(150)    NOT NULL,
    legal_name              VARCHAR(200),
    tax_code                VARCHAR(32),
    contact_phone           VARCHAR(30)     NOT NULL,
    is_demo                 BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_landlords_id_demo UNIQUE (id, is_demo),
    CONSTRAINT fk_landlords_user_demo FOREIGN KEY (user_id, is_demo)
        REFERENCES users (id, is_demo) ON DELETE RESTRICT
);

CREATE TABLE boarding_houses (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    code                            VARCHAR(32)     NOT NULL,
    name                            VARCHAR(150)    NOT NULL,
    address_line                    TEXT            NOT NULL,
    ward                            VARCHAR(100),
    district                        VARCHAR(100),
    province_city                   VARCHAR(100),
    billing_day                     SMALLINT        NOT NULL DEFAULT 25,
    due_day_offset                  SMALLINT        NOT NULL DEFAULT 10,
    proration_method                VARCHAR(32)     NOT NULL DEFAULT 'ACTUAL_CALENDAR_DAYS',
    rounding_mode                   VARCHAR(32)     NOT NULL DEFAULT 'HALF_UP_1_VND',
    ai_confidence_threshold         NUMERIC(4, 3)   NOT NULL DEFAULT 0.950,
    anomaly_multiplier              NUMERIC(4, 2)   NOT NULL DEFAULT 2.50,
    auto_approve_landlord_readings  BOOLEAN         NOT NULL DEFAULT TRUE,
    emergency_contact_phone         VARCHAR(30),
    status                          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_bh_landlord_code UNIQUE (landlord_id, code),
    CONSTRAINT uq_bh_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_bh_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_bh_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_bh_billing_day CHECK (billing_day BETWEEN 1 AND 28),
    CONSTRAINT chk_bh_due_offset CHECK (due_day_offset BETWEEN 1 AND 30),
    CONSTRAINT chk_bh_proration CHECK (proration_method IN ('ACTUAL_CALENDAR_DAYS', 'FIXED_30_DAYS')),
    CONSTRAINT chk_bh_rounding CHECK (rounding_mode IN ('HALF_UP_1_VND', 'HALF_UP_1000_VND')),
    CONSTRAINT chk_bh_ai_threshold CHECK (ai_confidence_threshold BETWEEN 0.500 AND 1.000),
    CONSTRAINT chk_bh_anomaly_mult CHECK (anomaly_multiplier BETWEEN 1.10 AND 10.00),
    CONSTRAINT chk_bh_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE INDEX idx_bh_landlord ON boarding_houses (landlord_id);

CREATE TABLE rooms (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    boarding_house_id   UUID            NOT NULL,
    is_demo             BOOLEAN         NOT NULL DEFAULT FALSE,
    code                VARCHAR(32)     NOT NULL,
    floor_label         VARCHAR(32),
    base_monthly_rent   NUMERIC(15, 0)  NOT NULL,
    max_occupants       SMALLINT        NOT NULL DEFAULT 4,
    status              VARCHAR(20)     NOT NULL DEFAULT 'AVAILABLE',
    version             BIGINT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_rooms_bh_code UNIQUE (boarding_house_id, code),
    CONSTRAINT uq_rooms_id_bh_landlord UNIQUE (id, boarding_house_id, landlord_id),
    CONSTRAINT uq_rooms_id_bh_landlord_demo UNIQUE (id, boarding_house_id, landlord_id, is_demo),
    CONSTRAINT fk_rooms_bh_landlord_demo FOREIGN KEY (boarding_house_id, landlord_id, is_demo)
        REFERENCES boarding_houses (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_rooms_rent CHECK (base_monthly_rent >= 0),
    CONSTRAINT chk_rooms_max_occ CHECK (max_occupants BETWEEN 1 AND 20),
    CONSTRAINT chk_rooms_status CHECK (status IN ('AVAILABLE', 'OCCUPIED', 'MAINTENANCE'))
);

CREATE INDEX idx_rooms_bh_status ON rooms (boarding_house_id, status);

CREATE TABLE meters (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    boarding_house_id   UUID            NOT NULL,
    is_demo             BOOLEAN         NOT NULL DEFAULT FALSE,
    meter_type          VARCHAR(20)     NOT NULL,
    serial_number       VARCHAR(64)     NOT NULL,
    max_digits          SMALLINT        NOT NULL DEFAULT 5,
    status              VARCHAR(20)     NOT NULL DEFAULT 'IN_STOCK',
    notes               TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_meters_bh_type_serial UNIQUE (boarding_house_id, meter_type, serial_number),
    CONSTRAINT uq_meters_id_bh_landlord_type UNIQUE (id, boarding_house_id, landlord_id, meter_type),
    CONSTRAINT fk_meters_bh_landlord_demo FOREIGN KEY (boarding_house_id, landlord_id, is_demo)
        REFERENCES boarding_houses (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_meters_type CHECK (meter_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_meters_digits CHECK (max_digits BETWEEN 4 AND 10),
    -- P0-6.4: Physical condition ONLY; active room installation is derived exclusively from meter_installations
    CONSTRAINT chk_meters_physical_status CHECK (status IN ('IN_STOCK', 'FAULTY', 'RETIRED'))
);

CREATE INDEX idx_meters_bh_status ON meters (boarding_house_id, meter_type, status);

-- =============================================================================
-- 3. TECHNICAL MEDIA MODULE (1 table: image_metadata)
-- =============================================================================

CREATE TABLE image_metadata (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    is_demo                     BOOLEAN         NOT NULL DEFAULT FALSE,
    bucket_name                 VARCHAR(100)    NOT NULL,
    image_key                   VARCHAR(512)    NOT NULL UNIQUE,
    image_sha256                CHAR(64),
    content_type                VARCHAR(100)    NOT NULL,
    file_size_bytes             BIGINT,
    storage_status              VARCHAR(20)     NOT NULL DEFAULT 'UPLOADING',
    image_variant               VARCHAR(20)     NOT NULL DEFAULT 'ORIGINAL',
    parent_original_image_id    UUID,
    upload_lease_expires_at     TIMESTAMPTZ     NOT NULL,
    cleanup_claimed_by          VARCHAR(64),
    cleanup_claimed_at          TIMESTAMPTZ,
    committed_at                TIMESTAMPTZ,
    deleted_at                  TIMESTAMPTZ,
    uploaded_by                 UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    uploaded_at                 TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_image_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_image_id_landlord_variant UNIQUE (id, landlord_id, image_variant),
    CONSTRAINT fk_image_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_image_parent_original_same_landlord FOREIGN KEY (parent_original_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_image_storage_status CHECK (storage_status IN ('UPLOADING', 'COMMITTED', 'DELETING', 'DELETED')),
    CONSTRAINT chk_image_variant CHECK (image_variant IN ('ORIGINAL', 'AI_CROPPED', 'ANNOTATED', 'THUMBNAIL')),
    CONSTRAINT chk_image_content_type CHECK (content_type IN (
        'image/jpeg', 'image/png', 'image/webp', 'application/pdf', 'video/mp4', 'video/webm'
    )),
    CONSTRAINT chk_image_committed_integrity CHECK (
        storage_status <> 'COMMITTED'
        OR (image_sha256 IS NOT NULL AND file_size_bytes IS NOT NULL AND file_size_bytes BETWEEN 1 AND 26214400)
    ),
    CONSTRAINT chk_image_variant_parent CHECK (
        (image_variant = 'ORIGINAL' AND parent_original_image_id IS NULL)
        OR (image_variant <> 'ORIGINAL' AND parent_original_image_id IS NOT NULL)
    ),
    CONSTRAINT chk_image_deleting_claim CHECK (
        storage_status NOT IN ('DELETING', 'DELETED')
        OR (cleanup_claimed_by IS NOT NULL AND cleanup_claimed_at IS NOT NULL)
    )
);

CREATE INDEX idx_orphan_media_cleanup ON image_metadata (upload_lease_expires_at)
    WHERE storage_status IN ('UPLOADING', 'DELETING');
CREATE INDEX idx_image_parent_original ON image_metadata (parent_original_image_id)
    WHERE parent_original_image_id IS NOT NULL;

-- =============================================================================
-- 4. CONTRACT MODULE (8 tables: tenants, tenant_accounts, contracts,
--    contract_service_fees, contract_occupants, handovers,
--    handover_attachments, deposit_transactions)
-- =============================================================================

CREATE TABLE tenants (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    user_id                     UUID,
    is_demo                     BOOLEAN         NOT NULL DEFAULT FALSE,
    full_name                   VARCHAR(150)    NOT NULL,
    phone                       VARCHAR(30),
    -- P1-13: Complete key-rotation-safe AES-256-GCM envelope without duplicated masked PII
    national_id_ciphertext      BYTEA,
    national_id_iv              BYTEA,
    national_id_key_version     SMALLINT,
    national_id_alg_version     VARCHAR(24),
    national_id_format_version  SMALLINT,
    privacy_notice_version      VARCHAR(32),
    consented_at                TIMESTAMPTZ,
    pseudonymized_at            TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tenants_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_tenants_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_tenants_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_tenants_user_demo FOREIGN KEY (user_id, is_demo)
        REFERENCES users (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_tenants_aes_gcm_envelope CHECK (
        (
            national_id_ciphertext IS NULL
            AND national_id_iv IS NULL
            AND national_id_key_version IS NULL
            AND national_id_alg_version IS NULL
            AND national_id_format_version IS NULL
        )
        OR (
            national_id_ciphertext IS NOT NULL
            AND national_id_iv IS NOT NULL
            AND OCTET_LENGTH(national_id_iv) = 12
            AND national_id_key_version IS NOT NULL AND national_id_key_version >= 1
            AND national_id_alg_version = 'AES-256-GCM'
            AND national_id_format_version IS NOT NULL AND national_id_format_version >= 1
        )
    )
);

CREATE UNIQUE INDEX uq_tenants_landlord_user ON tenants (landlord_id, user_id) WHERE user_id IS NOT NULL;
CREATE INDEX idx_tenants_landlord ON tenants (landlord_id);

CREATE TABLE tenant_accounts (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    primary_tenant_id           UUID            NOT NULL,
    is_demo                     BOOLEAN         NOT NULL DEFAULT FALSE,
    -- Controlled denormalization (Section 16): cached_credit_balance = SUM(credit_ledger_entries.signed_amount)
    cached_credit_balance       NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    -- Reserved amount while a CREDIT_REFUND payout is pending in payment_disbursements
    reserved_credit_balance     NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    status                      VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    version                     BIGINT          NOT NULL DEFAULT 0,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ta_landlord_primary_tenant UNIQUE (landlord_id, primary_tenant_id),
    CONSTRAINT uq_ta_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_ta_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_ta_tenant_landlord_demo FOREIGN KEY (primary_tenant_id, landlord_id, is_demo)
        REFERENCES tenants (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_ta_credit_balances CHECK (
        cached_credit_balance >= 0
        AND reserved_credit_balance >= 0
        AND reserved_credit_balance <= cached_credit_balance
    ),
    CONSTRAINT chk_ta_status CHECK (status IN ('ACTIVE', 'CLOSED'))
);

CREATE TABLE contracts (
    id                                  UUID            PRIMARY KEY,
    landlord_id                         UUID            NOT NULL,
    boarding_house_id                   UUID            NOT NULL,
    room_id                             UUID            NOT NULL,
    -- P1-18: Single source of truth for primary tenant via tenant_account_id -> tenant_accounts.primary_tenant_id
    tenant_account_id                   UUID            NOT NULL,
    is_demo                             BOOLEAN         NOT NULL DEFAULT FALSE,
    previous_contract_id                UUID            UNIQUE REFERENCES contracts (id) ON DELETE RESTRICT,
    contract_code                       VARCHAR(40)     NOT NULL,
    -- P0-7: Contractual calendar dates vs actual physical possession timestamps
    start_date                          DATE            NOT NULL,
    end_date                            DATE            NOT NULL,
    actual_move_in_at                   TIMESTAMPTZ,
    actual_move_out_at                  TIMESTAMPTZ,
    agreed_monthly_rent                 NUMERIC(15, 0)  NOT NULL,
    agreed_deposit_amount               NUMERIC(15, 0)  NOT NULL,
    -- Controlled denormalization: cached_deposit_held = SUM(deposit_transactions.signed_amount)
    cached_deposit_held                 NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    reserved_deposit_refund             NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    proration_method                    VARCHAR(32)     NOT NULL DEFAULT 'ACTUAL_CALENDAR_DAYS',
    occupancy_category                  VARCHAR(32)     NOT NULL DEFAULT 'UNCONFIGURED',
    electricity_supply_contract_type    VARCHAR(40)     NOT NULL DEFAULT 'LANDLORD_MASTER_METER_RESIDENTIAL',
    quota_eligibility_status            VARCHAR(40)     NOT NULL DEFAULT 'REQUIRES_LANDLORD_VERIFICATION',
    early_termination_notice_days       SMALLINT        NOT NULL DEFAULT 30,
    status                              VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    move_in_handover_completed_at       TIMESTAMPTZ,
    move_out_handover_completed_at      TIMESTAMPTZ,
    termination_reason                  TEXT,
    version                             BIGINT          NOT NULL DEFAULT 0,
    created_at                          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contracts_landlord_code UNIQUE (landlord_id, contract_code),
    CONSTRAINT uq_contracts_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_contracts_id_bh_landlord UNIQUE (id, boarding_house_id, landlord_id),
    CONSTRAINT uq_contracts_id_room_bh_landlord UNIQUE (id, room_id, boarding_house_id, landlord_id),
    CONSTRAINT uq_contracts_id_room_ta_landlord_demo UNIQUE (id, room_id, tenant_account_id, landlord_id, is_demo),
    CONSTRAINT fk_contracts_room_bh_landlord_demo FOREIGN KEY (room_id, boarding_house_id, landlord_id, is_demo)
        REFERENCES rooms (id, boarding_house_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_contracts_ta_landlord_demo FOREIGN KEY (tenant_account_id, landlord_id, is_demo)
        REFERENCES tenant_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_contracts_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_contracts_occupancy_order CHECK (
        actual_move_out_at IS NULL
        OR (actual_move_in_at IS NOT NULL AND actual_move_out_at > actual_move_in_at)
    ),
    CONSTRAINT chk_contracts_amounts CHECK (
        agreed_monthly_rent > 0
        AND agreed_deposit_amount >= 0
        AND cached_deposit_held >= 0
        AND reserved_deposit_refund >= 0
        AND reserved_deposit_refund <= cached_deposit_held
    ),
    CONSTRAINT chk_contracts_proration CHECK (proration_method IN ('ACTUAL_CALENDAR_DAYS', 'FIXED_30_DAYS')),
    CONSTRAINT chk_contracts_occ_cat CHECK (occupancy_category IN ('HOUSEHOLD', 'STUDENT_WORKER_SHARED', 'UNCONFIGURED')),
    CONSTRAINT chk_contracts_elec_supply CHECK (electricity_supply_contract_type IN (
        'DIRECT_UTILITY_CONTRACT', 'LANDLORD_MASTER_METER_RESIDENTIAL', 'NON_RESIDENTIAL_OTHER'
    )),
    CONSTRAINT chk_contracts_quota_status CHECK (quota_eligibility_status IN (
        'INDEPENDENT_HOUSEHOLD_QUOTA', 'PROPORTIONAL_DECLARATION_QUOTA',
        'UNDECLARED_UNDER_12M_TIER_2', 'REQUIRES_LANDLORD_VERIFICATION'
    )),
    -- P0-7: Preserve approved ContractStatus values (DRAFT, ACTIVE, ENDED, TERMINATED)
    CONSTRAINT chk_contracts_status CHECK (status IN ('DRAFT', 'ACTIVE', 'ENDED', 'TERMINATED')),
    CONSTRAINT chk_contracts_draft_no_possession CHECK (
        (status = 'DRAFT' AND actual_move_in_at IS NULL AND actual_move_out_at IS NULL)
        OR (status <> 'DRAFT' AND actual_move_in_at IS NOT NULL AND move_in_handover_completed_at IS NOT NULL)
    ),
    -- Note: status IN ('ENDED','TERMINATED') MAY temporarily have actual_move_out_at IS NULL when a contract
    -- expires or terminates before physical move-out handover is completed (overstay pending handover);
    -- in that state, ex_contracts_physical_possession & bidirectional trigger keep the Room OCCUPIED!
    CONSTRAINT chk_contracts_move_out_sync CHECK (
        (actual_move_out_at IS NULL AND move_out_handover_completed_at IS NULL)
        OR (actual_move_out_at IS NOT NULL AND move_out_handover_completed_at IS NOT NULL AND status IN ('ENDED', 'TERMINATED'))
    ),
    -- P0-7: Exact physical room possession exclusion using half-open [actual_move_in_at, actual_move_out_at)
    -- Supports same-day handover (outgoing ends at 10:00, incoming starts at 14:00) AND blocks new occupancy
    -- even if an ENDED/TERMINATED contract has not completed physical move-out handover (actual_move_out_at IS NULL -> infinity).
    CONSTRAINT ex_contracts_physical_possession EXCLUDE USING gist (
        room_id WITH =,
        tstzrange(actual_move_in_at, COALESCE(actual_move_out_at, 'infinity'::timestamptz), '[)') WITH &&
    ) WHERE (actual_move_in_at IS NOT NULL)
);

CREATE UNIQUE INDEX uq_active_contract_per_room ON contracts (room_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_contracts_room_status ON contracts (room_id, status);
CREATE INDEX idx_contracts_ta_status ON contracts (tenant_account_id, status);
CREATE INDEX idx_contracts_expiry_scan ON contracts (end_date, boarding_house_id) WHERE status = 'ACTIVE';

CREATE TABLE contract_service_fees (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    contract_id         UUID            NOT NULL,
    fee_code            VARCHAR(32)     NOT NULL,
    fee_name            VARCHAR(120)    NOT NULL,
    pricing_basis       VARCHAR(24)     NOT NULL DEFAULT 'FIXED_PER_ROOM',
    unit_amount         NUMERIC(15, 0)  NOT NULL,
    is_prorated         BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contract_service_fee_code UNIQUE (contract_id, fee_code),
    CONSTRAINT fk_csf_contract_landlord FOREIGN KEY (contract_id, landlord_id)
        REFERENCES contracts (id, landlord_id) ON DELETE CASCADE,
    CONSTRAINT chk_csf_code CHECK (fee_code IN ('TRASH', 'WIFI', 'PARKING', 'COMMON_AREA_MGMT', 'SECURITY', 'OTHER')),
    CONSTRAINT chk_csf_basis CHECK (pricing_basis IN ('FIXED_PER_ROOM', 'PER_OCCUPANT')),
    CONSTRAINT chk_csf_amount CHECK (unit_amount >= 0)
);

CREATE TABLE contract_occupants (
    id                                          UUID            PRIMARY KEY,
    landlord_id                                 UUID            NOT NULL,
    contract_id                                 UUID            NOT NULL,
    tenant_id                                   UUID            NOT NULL,
    occupant_role                               VARCHAR(24)     NOT NULL,
    residency_status                            VARCHAR(32)     NOT NULL DEFAULT 'UNVERIFIED',
    residency_verified_at                       TIMESTAMPTZ,
    declared_to_supplier_at                     TIMESTAMPTZ,
    electricity_supplier_declaration_reference  VARCHAR(120),
    is_quota_eligible                           BOOLEAN         NOT NULL DEFAULT FALSE,
    moved_in_date                               DATE,
    moved_out_date                              DATE,
    created_at                                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contract_occupant UNIQUE (contract_id, tenant_id),
    CONSTRAINT fk_co_contract_landlord FOREIGN KEY (contract_id, landlord_id)
        REFERENCES contracts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_co_tenant_landlord FOREIGN KEY (tenant_id, landlord_id)
        REFERENCES tenants (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_occupant_role CHECK (occupant_role IN ('PRIMARY_BILLING', 'CO_OCCUPANT')),
    CONSTRAINT chk_occupant_residency CHECK (residency_status IN ('UNVERIFIED', 'TEMPORARY_RESIDENCE_VERIFIED', 'PERMANENT_RESIDENCE_VERIFIED')),
    CONSTRAINT chk_occupant_quota_evidence CHECK (
        NOT is_quota_eligible
        OR (
            residency_verified_at IS NOT NULL
            AND declared_to_supplier_at IS NOT NULL
            AND electricity_supplier_declaration_reference IS NOT NULL
        )
    )
);

CREATE UNIQUE INDEX uq_primary_occupant_per_contract
    ON contract_occupants (contract_id) WHERE occupant_role = 'PRIMARY_BILLING';

CREATE TABLE handovers (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    boarding_house_id       UUID            NOT NULL,
    room_id                 UUID            NOT NULL,
    contract_id             UUID            NOT NULL,
    handover_type           VARCHAR(20)     NOT NULL,
    occurred_at             TIMESTAMPTZ     NOT NULL,
    local_handover_date     DATE            NOT NULL,
    checklist_json          JSONB           NOT NULL DEFAULT '{}'::jsonb,
    notes                   TEXT,
    confirmed_by            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_handover_contract_type UNIQUE (contract_id, handover_type),
    CONSTRAINT uq_handover_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_handover_id_room_bh_landlord UNIQUE (id, room_id, boarding_house_id, landlord_id),
    CONSTRAINT uq_handover_id_contract_landlord UNIQUE (id, contract_id, landlord_id),
    CONSTRAINT fk_handover_contract_room_bh_landlord FOREIGN KEY (contract_id, room_id, boarding_house_id, landlord_id)
        REFERENCES contracts (id, room_id, boarding_house_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_handover_type CHECK (handover_type IN ('MOVE_IN', 'MOVE_OUT'))
);

CREATE TABLE handover_attachments (
    handover_id     UUID        NOT NULL,
    landlord_id     UUID        NOT NULL,
    image_id        UUID        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (handover_id, image_id),
    CONSTRAINT fk_ha_handover_landlord FOREIGN KEY (handover_id, landlord_id)
        REFERENCES handovers (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ha_image_landlord FOREIGN KEY (image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT
);

-- =============================================================================
-- 5. METERING MODULE (3 tables: meter_installations, meter_readings, vision_ai_outbox)
-- =============================================================================

CREATE TABLE meter_installations (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    boarding_house_id       UUID            NOT NULL,
    room_id                 UUID            NOT NULL,
    meter_id                UUID            NOT NULL,
    meter_type              VARCHAR(20)     NOT NULL,
    installed_at            TIMESTAMPTZ     NOT NULL,
    -- P0-6.1: Authoritative single source of truth for initial & final installation readings
    initial_reading         NUMERIC(12, 3)  NOT NULL,
    initial_photo_image_id  UUID            NOT NULL,
    install_reason          TEXT,
    installed_by            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    removed_at              TIMESTAMPTZ,
    -- P0-6.3: Unreadable damaged old meter handling without fabricating measurements
    final_reading_status    VARCHAR(16),
    final_reading           NUMERIC(12, 3),
    final_photo_image_id    UUID,
    removal_reason          TEXT,
    removed_by              UUID            REFERENCES users (id) ON DELETE RESTRICT,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_mi_id_room_bh_landlord UNIQUE (id, room_id, boarding_house_id, landlord_id),
    CONSTRAINT fk_mi_room_bh_landlord FOREIGN KEY (room_id, boarding_house_id, landlord_id)
        REFERENCES rooms (id, boarding_house_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mi_meter_bh_landlord_type FOREIGN KEY (meter_id, boarding_house_id, landlord_id, meter_type)
        REFERENCES meters (id, boarding_house_id, landlord_id, meter_type) ON DELETE RESTRICT,
    CONSTRAINT fk_mi_initial_image_landlord FOREIGN KEY (initial_photo_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mi_final_image_landlord FOREIGN KEY (final_photo_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mi_meter_type CHECK (meter_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_mi_status CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT chk_mi_initial_non_neg CHECK (initial_reading >= 0),
    CONSTRAINT chk_mi_dates CHECK (removed_at IS NULL OR removed_at > installed_at),
    CONSTRAINT chk_mi_final_status_vals CHECK (
        final_reading_status IS NULL OR final_reading_status IN ('READABLE', 'UNREADABLE')
    ),
    -- P0-6.3 & P0-6.5: Exact ACTIVE vs CLOSED READABLE/UNREADABLE invariants
    CONSTRAINT chk_mi_active_vs_closed_state CHECK (
        (
            status = 'ACTIVE'
            AND removed_at IS NULL
            AND final_reading_status IS NULL
            AND final_reading IS NULL
            AND final_photo_image_id IS NULL
        )
        OR (
            status = 'CLOSED'
            AND removed_at IS NOT NULL
            AND removal_reason IS NOT NULL
            AND LENGTH(BTRIM(removal_reason)) > 0
            AND final_photo_image_id IS NOT NULL
            AND (
                (final_reading_status = 'READABLE' AND final_reading IS NOT NULL AND final_reading >= initial_reading)
                OR (final_reading_status = 'UNREADABLE' AND final_reading IS NULL)
            )
        )
    ),
    -- P0-6.5: Half-open [installed_at, removed_at) GiST exclusions (COALESCE to infinity when ACTIVE)
    CONSTRAINT ex_mi_room_type_time EXCLUDE USING gist (
        room_id WITH =,
        meter_type WITH =,
        tstzrange(installed_at, COALESCE(removed_at, 'infinity'::timestamptz), '[)') WITH &&
    ),
    CONSTRAINT ex_mi_physical_meter_time EXCLUDE USING gist (
        meter_id WITH =,
        tstzrange(installed_at, COALESCE(removed_at, 'infinity'::timestamptz), '[)') WITH &&
    )
);

CREATE UNIQUE INDEX uq_mi_active_room_type ON meter_installations (room_id, meter_type) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX uq_mi_active_physical_meter ON meter_installations (meter_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_mi_room_status ON meter_installations (room_id, status);
CREATE INDEX idx_mi_meter_status ON meter_installations (meter_id, status);

CREATE TABLE meter_readings (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    boarding_house_id           UUID            NOT NULL,
    room_id                     UUID            NOT NULL,
    meter_installation_id       UUID            NOT NULL,
    -- P0-6.1 & P0-6.6: PERIODIC_MONTHLY vs HANDOVER_CUTOFF (no duplicated installation initial/final or ESTIMATED)
    reading_type                VARCHAR(24)     NOT NULL,
    -- P1-8: Canonical DATE storing the 1st day of the billing month (e.g. 2026-06-01)
    billing_period              DATE,
    handover_id                 UUID,
    previous_approved_reading_id UUID           REFERENCES meter_readings (id) ON DELETE RESTRICT,
    previous_reading_snapshot   NUMERIC(12, 3)  NOT NULL,
    ai_extracted_value          NUMERIC(12, 3),
    effective_reading_value     NUMERIC(12, 3),
    ai_confidence               NUMERIC(4, 3),
    original_photo_image_id     UUID            NOT NULL,
    roi_photo_image_id          UUID,
    anomaly_flags               JSONB           NOT NULL DEFAULT '[]'::jsonb,
    manual_override_reason      TEXT,
    status                      VARCHAR(20)     NOT NULL DEFAULT 'SUBMITTED',
    superseded_by_reading_id    UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    submitted_by                UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    submitted_at                TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    reviewed_by                 UUID            REFERENCES users (id) ON DELETE RESTRICT,
    reviewed_at                 TIMESTAMPTZ,
    CONSTRAINT uq_mr_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_mr_mi_room_bh_landlord FOREIGN KEY (meter_installation_id, room_id, boarding_house_id, landlord_id)
        REFERENCES meter_installations (id, room_id, boarding_house_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mr_handover_room_bh_landlord FOREIGN KEY (handover_id, room_id, boarding_house_id, landlord_id)
        REFERENCES handovers (id, room_id, boarding_house_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mr_orig_image_landlord FOREIGN KEY (original_photo_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mr_roi_image_landlord FOREIGN KEY (roi_photo_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mr_reading_type CHECK (reading_type IN ('PERIODIC_MONTHLY', 'HANDOVER_CUTOFF')),
    CONSTRAINT chk_mr_type_discriminator CHECK (
        (reading_type = 'PERIODIC_MONTHLY' AND billing_period IS NOT NULL AND handover_id IS NULL)
        OR (reading_type = 'HANDOVER_CUTOFF' AND handover_id IS NOT NULL)
    ),
    CONSTRAINT chk_mr_billing_period_first_of_month CHECK (
        billing_period IS NULL OR billing_period = DATE_TRUNC('month', billing_period)::date
    ),
    CONSTRAINT chk_mr_status CHECK (status IN (
        'SUBMITTED', 'AI_VERIFIED', 'PENDING_REVIEW', 'APPROVED', 'REJECTED', 'SUPERSEDED'
    )),
    CONSTRAINT chk_mr_prev_non_neg CHECK (previous_reading_snapshot >= 0),
    CONSTRAINT chk_mr_confidence CHECK (ai_confidence IS NULL OR (ai_confidence BETWEEN 0.000 AND 1.000)),
    CONSTRAINT chk_mr_approved_monotonic CHECK (
        status <> 'APPROVED'
        OR (effective_reading_value IS NOT NULL AND effective_reading_value >= previous_reading_snapshot)
    ),
    CONSTRAINT chk_mr_manual_reason CHECK (
        status <> 'APPROVED'
        OR ai_extracted_value IS NULL
        OR effective_reading_value = ai_extracted_value
        OR (manual_override_reason IS NOT NULL AND LENGTH(BTRIM(manual_override_reason)) > 0)
    )
);

-- P0-6.6: Separate partial unique indexes for Periodic Monthly vs Handover Cutoff (allows multiple handovers in 1 month)
CREATE UNIQUE INDEX uq_mr_approved_periodic
    ON meter_readings (meter_installation_id, billing_period)
    WHERE status = 'APPROVED' AND reading_type = 'PERIODIC_MONTHLY';

CREATE UNIQUE INDEX uq_mr_approved_handover
    ON meter_readings (handover_id, meter_installation_id)
    WHERE status = 'APPROVED' AND reading_type = 'HANDOVER_CUTOFF';

CREATE INDEX idx_mr_install_submitted ON meter_readings (meter_installation_id, submitted_at DESC);
CREATE INDEX idx_mr_handover_install ON meter_readings (handover_id, meter_installation_id) WHERE handover_id IS NOT NULL;

CREATE TABLE vision_ai_outbox (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    meter_reading_id    UUID            NOT NULL UNIQUE,
    idempotency_key     VARCHAR(100)    NOT NULL UNIQUE,
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    worker_claim_id     VARCHAR(64),
    locked_at           TIMESTAMPTZ,
    lease_expires_at    TIMESTAMPTZ,
    attempt_count       SMALLINT        NOT NULL DEFAULT 0,
    max_attempts        SMALLINT        NOT NULL DEFAULT 3,
    next_attempt_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    last_error          TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_vao_reading_landlord FOREIGN KEY (meter_reading_id, landlord_id)
        REFERENCES meter_readings (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_vao_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED_FALLBACK')),
    CONSTRAINT chk_vao_attempts CHECK (attempt_count >= 0 AND max_attempts >= 1)
);

CREATE INDEX idx_vao_claimable ON vision_ai_outbox (status, next_attempt_at, lease_expires_at)
    WHERE status IN ('PENDING', 'PROCESSING');

-- =============================================================================
-- 6. BILLING MODULE (6 tables: utility_tariffs, utility_tariff_tiers,
--    master_utility_bills, invoices, invoice_lines, invoice_adjustments)
--    + CONTRACT MODULE's deposit_transactions & DISPUTE MODULE (2 tables)
-- =============================================================================

CREATE TABLE utility_tariffs (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    boarding_house_id   UUID            NOT NULL,
    utility_type        VARCHAR(20)     NOT NULL,
    version_no          INTEGER         NOT NULL,
    pricing_method      VARCHAR(40)     NOT NULL,
    vat_rate            NUMERIC(5, 4)   NOT NULL DEFAULT 0.0800,
    legal_decision_ref  VARCHAR(120),
    effective_from      DATE            NOT NULL,
    effective_to        DATE,
    created_by          UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tariff_id_bh_landlord UNIQUE (id, boarding_house_id, landlord_id),
    CONSTRAINT uq_tariff_bh_type_ver UNIQUE (boarding_house_id, utility_type, version_no),
    CONSTRAINT fk_tariff_bh_landlord FOREIGN KEY (boarding_house_id, landlord_id)
        REFERENCES boarding_houses (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_tariff_utility_type CHECK (utility_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_tariff_version CHECK (version_no >= 1),
    CONSTRAINT chk_tariff_pricing_method CHECK (pricing_method IN (
        'REGULATED_RENTAL_ELECTRICITY', 'PROGRESSIVE_TIERED', 'FLAT', 'WATER_FLAT', 'WATER_TIERED'
    )),
    CONSTRAINT chk_tariff_vat CHECK (vat_rate BETWEEN 0 AND 1),
    CONSTRAINT chk_tariff_dates CHECK (effective_to IS NULL OR effective_to > effective_from),
    CONSTRAINT ex_tariff_effective_daterange EXCLUDE USING gist (
        boarding_house_id WITH =,
        utility_type WITH =,
        daterange(effective_from, COALESCE(effective_to, 'infinity'::date), '[)') WITH &&
    )
);

CREATE INDEX idx_tariffs_bh_type_effective ON utility_tariffs (boarding_house_id, utility_type, effective_from DESC);

CREATE TABLE utility_tariff_tiers (
    id              UUID            PRIMARY KEY,
    tariff_id       UUID            NOT NULL REFERENCES utility_tariffs (id) ON DELETE CASCADE,
    tier_order      SMALLINT        NOT NULL,
    from_unit       NUMERIC(12, 3)  NOT NULL,
    to_unit         NUMERIC(12, 3),
    unit_price      NUMERIC(15, 2)  NOT NULL,
    CONSTRAINT uq_tariff_tier_order UNIQUE (tariff_id, tier_order),
    CONSTRAINT chk_tier_order CHECK (tier_order >= 1),
    CONSTRAINT chk_tier_bounds CHECK (from_unit >= 0 AND (to_unit IS NULL OR to_unit > from_unit)),
    CONSTRAINT chk_tier_price CHECK (unit_price >= 0)
);

CREATE TABLE master_utility_bills (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    boarding_house_id       UUID            NOT NULL,
    utility_type            VARCHAR(20)     NOT NULL,
    provider_code           VARCHAR(64)     NOT NULL DEFAULT 'DEFAULT_PROVIDER',
    billing_period          DATE            NOT NULL,
    period_start            DATE            NOT NULL,
    period_end              DATE            NOT NULL,
    total_consumption       NUMERIC(12, 3)  NOT NULL,
    common_area_consumption NUMERIC(12, 3)  NOT NULL DEFAULT 0,
    subtotal_before_vat     NUMERIC(15, 0)  NOT NULL,
    vat_amount              NUMERIC(15, 0)  NOT NULL,
    total_amount            NUMERIC(15, 0)  NOT NULL,
    -- Controlled denormalization updated under FOR UPDATE lock on master_utility_bills (BR-23)
    allocated_room_subtotal NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    allocated_room_total    NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    bill_image_id           UUID,
    recorded_by             UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_master_bill_bh_type_prov_period UNIQUE (boarding_house_id, utility_type, provider_code, billing_period),
    CONSTRAINT fk_mub_bh_landlord FOREIGN KEY (boarding_house_id, landlord_id)
        REFERENCES boarding_houses (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mub_image_landlord FOREIGN KEY (bill_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mub_type CHECK (utility_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_mub_period_first_day CHECK (billing_period = DATE_TRUNC('month', billing_period)::date),
    CONSTRAINT chk_mub_dates CHECK (period_end >= period_start),
    CONSTRAINT chk_mub_amounts CHECK (
        total_consumption >= 0
        AND common_area_consumption >= 0
        AND common_area_consumption <= total_consumption
        AND subtotal_before_vat >= 0
        AND vat_amount >= 0
        AND total_amount = subtotal_before_vat + vat_amount
        AND allocated_room_subtotal >= 0
        AND allocated_room_total >= 0
        AND (utility_type <> 'ELECTRICITY' OR allocated_room_total <= total_amount)
    )
);

CREATE TABLE invoices (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    boarding_house_id               UUID            NOT NULL,
    room_id                         UUID            NOT NULL,
    contract_id                     UUID            NOT NULL,
    tenant_account_id               UUID            NOT NULL,
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    invoice_number                  VARCHAR(40)     NOT NULL,
    invoice_type                    VARCHAR(24)     NOT NULL DEFAULT 'MONTHLY_CYCLE',
    move_out_handover_id            UUID,
    supplement_source_ref           VARCHAR(100),
    billing_period                  DATE            NOT NULL,
    period_start                    DATE            NOT NULL,
    period_end                      DATE            NOT NULL,
    calendar_days_in_month          SMALLINT        NOT NULL,
    chargeable_days                 SMALLINT        NOT NULL,
    issue_date                      DATE,
    published_at                    TIMESTAMPTZ,
    due_date                        DATE,
    -- P0-5: Definitive Invoice & Adjustment Accounting Model (Debit Notes are separate receivables!)
    original_gross_total            NUMERIC(15, 0)  NOT NULL,
    posted_credit_notes             NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    cash_allocated                  NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    credit_applied                  NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    excess_credited_total           NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    invoice_status                  VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    payment_status                  VARCHAR(20)     NOT NULL DEFAULT 'UNPAID',
    vietqr_reference                VARCHAR(32)     UNIQUE,
    replaces_invoice_id             UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    financial_snapshot_json         JSONB,
    version                         BIGINT          NOT NULL DEFAULT 0,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_invoices_landlord_number UNIQUE (landlord_id, invoice_number),
    CONSTRAINT uq_invoices_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_invoices_id_ta_landlord_demo UNIQUE (id, tenant_account_id, landlord_id, is_demo),
    CONSTRAINT fk_invoices_contract_room_ta_landlord_demo
        FOREIGN KEY (contract_id, room_id, tenant_account_id, landlord_id, is_demo)
        REFERENCES contracts (id, room_id, tenant_account_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_invoices_bh_landlord_demo FOREIGN KEY (boarding_house_id, landlord_id, is_demo)
        REFERENCES boarding_houses (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_invoices_move_out_handover FOREIGN KEY (move_out_handover_id, contract_id, landlord_id)
        REFERENCES handovers (id, contract_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_inv_type CHECK (invoice_type IN ('MONTHLY_CYCLE', 'MOVE_OUT_FINAL', 'MANUAL_SUPPLEMENT')),
    CONSTRAINT chk_inv_type_requirements CHECK (
        (invoice_type = 'MONTHLY_CYCLE' AND move_out_handover_id IS NULL)
        OR (invoice_type = 'MOVE_OUT_FINAL' AND move_out_handover_id IS NOT NULL)
        OR (invoice_type = 'MANUAL_SUPPLEMENT' AND supplement_source_ref IS NOT NULL)
    ),
    CONSTRAINT chk_inv_period_first_day CHECK (billing_period = DATE_TRUNC('month', billing_period)::date),
    CONSTRAINT chk_inv_dates CHECK (period_end >= period_start),
    CONSTRAINT chk_inv_cal_days CHECK (calendar_days_in_month BETWEEN 28 AND 31),
    CONSTRAINT chk_inv_chg_days CHECK (chargeable_days BETWEEN 0 AND calendar_days_in_month),
    CONSTRAINT chk_inv_status CHECK (invoice_status IN ('DRAFT', 'ISSUED', 'VOIDED', 'SUPERSEDED')),
    CONSTRAINT chk_inv_pay_status CHECK (payment_status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID')),
    -- P0-5.5: AdjustedInvoiceObligation = original_gross_total - posted_credit_notes >= 0
    CONSTRAINT chk_inv_accounting_equations CHECK (
        original_gross_total >= 0
        AND posted_credit_notes >= 0
        AND posted_credit_notes <= original_gross_total
        AND cash_allocated >= 0
        AND credit_applied >= 0
        AND excess_credited_total >= 0
        AND excess_credited_total <= GREATEST((cash_allocated + credit_applied) - (original_gross_total - posted_credit_notes), 0)
    ),
    CONSTRAINT chk_inv_payment_status_sync CHECK (
        (payment_status = 'PAID' AND (cash_allocated + credit_applied) >= (original_gross_total - posted_credit_notes))
        OR (payment_status = 'UNPAID' AND (cash_allocated + credit_applied) = 0 AND (original_gross_total - posted_credit_notes) > 0)
        OR (payment_status = 'PARTIALLY_PAID' AND (cash_allocated + credit_applied) > 0 AND (cash_allocated + credit_applied) < (original_gross_total - posted_credit_notes))
    ),
    -- P1-9.1 & P1-9.3: Paid/partially paid invoices MUST remain ISSUED; DRAFT allows NULL snapshot
    CONSTRAINT chk_inv_settled_cannot_void_or_supersede CHECK (
        invoice_status NOT IN ('VOIDED', 'SUPERSEDED') OR (cash_allocated + credit_applied) = 0
    ),
    CONSTRAINT chk_inv_issued_snapshot CHECK (
        invoice_status <> 'ISSUED'
        OR (financial_snapshot_json IS NOT NULL AND issue_date IS NOT NULL AND due_date IS NOT NULL)
    )
);

-- P1-9: Type-specific partial unique indexes
CREATE UNIQUE INDEX uq_inv_monthly_cycle_active
    ON invoices (contract_id, billing_period)
    WHERE invoice_type = 'MONTHLY_CYCLE' AND invoice_status IN ('DRAFT', 'ISSUED');

CREATE UNIQUE INDEX uq_inv_move_out_final_active
    ON invoices (contract_id, move_out_handover_id)
    WHERE invoice_type = 'MOVE_OUT_FINAL' AND invoice_status IN ('DRAFT', 'ISSUED');

CREATE UNIQUE INDEX uq_inv_manual_supplement_source
    ON invoices (landlord_id, supplement_source_ref)
    WHERE invoice_type = 'MANUAL_SUPPLEMENT' AND invoice_status <> 'VOIDED';

CREATE INDEX idx_invoices_ta_period ON invoices (tenant_account_id, billing_period DESC);
CREATE INDEX idx_invoices_overdue_scan ON invoices (due_date, contract_id)
    WHERE invoice_status = 'ISSUED' AND payment_status IN ('UNPAID', 'PARTIALLY_PAID');

CREATE TABLE invoice_lines (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    invoice_id              UUID            NOT NULL,
    line_order              SMALLINT        NOT NULL,
    line_type               VARCHAR(36)     NOT NULL,
    description             TEXT            NOT NULL,
    meter_installation_id   UUID            REFERENCES meter_installations (id) ON DELETE RESTRICT,
    start_reading_id        UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    end_reading_id          UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    tariff_id               UUID            REFERENCES utility_tariffs (id) ON DELETE RESTRICT,
    quantity                NUMERIC(12, 3)  NOT NULL,
    unit_price_snapshot     NUMERIC(15, 2)  NOT NULL,
    tier_breakdown_json     JSONB,
    line_amount             NUMERIC(15, 0)  NOT NULL,
    draft_edit_reason       TEXT,
    CONSTRAINT uq_invoice_line_order UNIQUE (invoice_id, line_order),
    CONSTRAINT fk_il_invoice_landlord FOREIGN KEY (invoice_id, landlord_id)
        REFERENCES invoices (id, landlord_id) ON DELETE CASCADE,
    CONSTRAINT chk_inv_line_type CHECK (line_type IN (
        'RENT', 'ELECTRICITY', 'WATER', 'SERVICE_FEE', 'MANUAL_DRAFT_ADJUSTMENT'
    ))
);

-- Contract Module's deposit_transactions placed after invoices so related_invoice_id has a composite FK
CREATE TABLE deposit_transactions (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    contract_id         UUID            NOT NULL,
    tx_type             VARCHAR(36)     NOT NULL,
    signed_amount       NUMERIC(15, 0)  NOT NULL,
    balance_after       NUMERIC(15, 0)  NOT NULL,
    related_invoice_id  UUID,
    disbursement_id     UUID,
    evidence_image_id   UUID,
    idempotency_key     VARCHAR(100)    NOT NULL UNIQUE,
    description         TEXT            NOT NULL,
    actor_id            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_deposit_tx_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_dep_contract_landlord FOREIGN KEY (contract_id, landlord_id)
        REFERENCES contracts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_dep_invoice_landlord FOREIGN KEY (related_invoice_id, landlord_id)
        REFERENCES invoices (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_dep_image_landlord FOREIGN KEY (evidence_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_dep_tx_type CHECK (tx_type IN (
        'INITIAL_COLLECTION', 'ADDITIONAL_COLLECTION', 'RENEWAL_CARRYOVER_OUT',
        'RENEWAL_CARRYOVER_IN', 'DEDUCTION_UNPAID_INVOICE', 'DEDUCTION_DAMAGE',
        'DEDUCTION_EARLY_TERMINATION', 'REFUND_TO_TENANT', 'DEPOSIT_ADJUSTMENT'
    )),
    CONSTRAINT chk_dep_sign_and_balance CHECK (
        signed_amount <> 0
        AND balance_after >= 0
        AND (
            (tx_type IN ('INITIAL_COLLECTION', 'ADDITIONAL_COLLECTION', 'RENEWAL_CARRYOVER_IN') AND signed_amount > 0)
            OR (tx_type IN ('RENEWAL_CARRYOVER_OUT', 'DEDUCTION_UNPAID_INVOICE', 'DEDUCTION_DAMAGE', 'DEDUCTION_EARLY_TERMINATION', 'REFUND_TO_TENANT') AND signed_amount < 0)
            OR (tx_type = 'DEPOSIT_ADJUSTMENT')
        )
    ),
    CONSTRAINT chk_dep_damage_evidence CHECK (
        tx_type <> 'DEDUCTION_DAMAGE' OR evidence_image_id IS NOT NULL
    )
);

CREATE INDEX idx_deposit_tx_contract ON deposit_transactions (contract_id, created_at);

-- =============================================================================
-- 7. DISPUTE MODULE (2 tables: disputes, dispute_attachments)
-- =============================================================================

CREATE TABLE disputes (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    tenant_account_id           UUID            NOT NULL,
    target_invoice_id           UUID,
    target_meter_reading_id     UUID,
    dispute_tier                VARCHAR(24)     NOT NULL,
    status                      VARCHAR(20)     NOT NULL,
    disputed_component          VARCHAR(32)     NOT NULL,
    tenant_reason               TEXT            NOT NULL,
    late_justification          TEXT,
    landlord_decision_reason    TEXT,
    submitted_by                UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    submitted_at                TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    reviewed_by                 UUID            REFERENCES users (id) ON DELETE RESTRICT,
    resolved_at                 TIMESTAMPTZ,
    CONSTRAINT uq_disputes_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_disputes_ta_landlord FOREIGN KEY (tenant_account_id, landlord_id)
        REFERENCES tenant_accounts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_disputes_invoice_landlord FOREIGN KEY (target_invoice_id, landlord_id)
        REFERENCES invoices (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_disputes_reading_landlord FOREIGN KEY (target_meter_reading_id, landlord_id)
        REFERENCES meter_readings (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_dispute_target CHECK (num_nonnulls(target_invoice_id, target_meter_reading_id) >= 1),
    CONSTRAINT chk_dispute_tier CHECK (dispute_tier IN ('STANDARD', 'EXCEPTIONAL_LATE')),
    CONSTRAINT chk_dispute_status CHECK (status IN (
        'OPEN', 'LATE_REQUESTED', 'UNDER_REVIEW', 'ACCEPTED', 'REJECTED', 'RESOLVED'
    )),
    CONSTRAINT chk_dispute_late_just CHECK (
        dispute_tier <> 'EXCEPTIONAL_LATE' OR (late_justification IS NOT NULL AND LENGTH(BTRIM(late_justification)) > 0)
    ),
    CONSTRAINT chk_dispute_decision_reason CHECK (
        (status <> 'REJECTED' AND dispute_tier <> 'EXCEPTIONAL_LATE')
        OR status IN ('OPEN', 'LATE_REQUESTED', 'UNDER_REVIEW')
        OR (landlord_decision_reason IS NOT NULL AND LENGTH(BTRIM(landlord_decision_reason)) > 0)
    )
);

CREATE INDEX idx_disputes_blocking_reading
    ON disputes (target_meter_reading_id)
    WHERE status IN ('OPEN', 'LATE_REQUESTED', 'UNDER_REVIEW', 'ACCEPTED');

CREATE TABLE dispute_attachments (
    dispute_id      UUID        NOT NULL,
    landlord_id     UUID        NOT NULL,
    image_id        UUID        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (dispute_id, image_id),
    CONSTRAINT fk_da_dispute_landlord FOREIGN KEY (dispute_id, landlord_id)
        REFERENCES disputes (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_da_image_landlord FOREIGN KEY (image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT
);

-- Billing Module's invoice_adjustments (placed right after disputes so related_dispute_id has Composite FK)
CREATE TABLE invoice_adjustments (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    tenant_account_id           UUID            NOT NULL,
    is_demo                     BOOLEAN         NOT NULL DEFAULT FALSE,
    original_invoice_id         UUID            NOT NULL,
    related_dispute_id          UUID,
    reverses_adjustment_id      UUID            REFERENCES invoice_adjustments (id) ON DELETE RESTRICT,
    adjustment_code             VARCHAR(32)     NOT NULL,
    adjustment_type             VARCHAR(20)     NOT NULL,
    -- P0-5.4: DRAFT | POSTED | CANCELLED (Immutable once POSTED!)
    status                      VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    difference_amount           NUMERIC(15, 0)  NOT NULL,
    -- P0-5.3 & P0-5.5: Independent Debit Note Receivable Settlement Tracking
    debit_cash_allocated        NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    debit_credit_applied        NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    debit_payment_status        VARCHAR(20)     NOT NULL DEFAULT 'NOT_APPLICABLE',
    debit_due_date              DATE,
    debit_vietqr_reference      VARCHAR(32)     UNIQUE,
    evidence_image_id           UUID,
    idempotency_key             VARCHAR(100)    NOT NULL UNIQUE,
    reason                      TEXT            NOT NULL,
    posted_by                   UUID            REFERENCES users (id) ON DELETE RESTRICT,
    posted_at                   TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_adj_landlord_code UNIQUE (landlord_id, adjustment_code),
    CONSTRAINT uq_adj_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_adj_id_ta_landlord_demo_type UNIQUE (id, tenant_account_id, landlord_id, is_demo, adjustment_type),
    CONSTRAINT fk_adj_orig_inv_ta_landlord_demo FOREIGN KEY (original_invoice_id, tenant_account_id, landlord_id, is_demo)
        REFERENCES invoices (id, tenant_account_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_adj_dispute_landlord FOREIGN KEY (related_dispute_id, landlord_id)
        REFERENCES disputes (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_adj_image_landlord FOREIGN KEY (evidence_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_adj_type CHECK (adjustment_type IN ('CREDIT_NOTE', 'DEBIT_NOTE')),
    CONSTRAINT chk_adj_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    CONSTRAINT chk_adj_diff_pos CHECK (difference_amount > 0),
    CONSTRAINT chk_adj_debit_pay_status CHECK (debit_payment_status IN (
        'NOT_APPLICABLE', 'UNPAID', 'PARTIALLY_PAID', 'PAID'
    )),
    CONSTRAINT chk_adj_type_settlement_rules CHECK (
        (
            adjustment_type = 'CREDIT_NOTE'
            AND debit_payment_status = 'NOT_APPLICABLE'
            AND debit_cash_allocated = 0
            AND debit_credit_applied = 0
        )
        OR (
            adjustment_type = 'DEBIT_NOTE'
            AND debit_cash_allocated >= 0
            AND debit_credit_applied >= 0
            AND (debit_cash_allocated + debit_credit_applied) <= difference_amount
            AND (
                (status <> 'POSTED' AND debit_payment_status IN ('NOT_APPLICABLE', 'UNPAID'))
                OR (status = 'POSTED' AND (
                    (debit_payment_status = 'UNPAID' AND (debit_cash_allocated + debit_credit_applied) = 0)
                    OR (debit_payment_status = 'PARTIALLY_PAID' AND (debit_cash_allocated + debit_credit_applied) > 0 AND (debit_cash_allocated + debit_credit_applied) < difference_amount)
                    OR (debit_payment_status = 'PAID' AND (debit_cash_allocated + debit_credit_applied) = difference_amount)
                ))
            )
        )
    )
);

CREATE INDEX idx_adj_orig_invoice ON invoice_adjustments (original_invoice_id, status);

-- =============================================================================
-- 8. PAYMENT MODULE (8 tables: landlord_bank_accounts, incoming_payment_events,
--    payment_transactions, tenant_payment_reports, payment_allocations,
--    payment_allocation_reversals, payment_disbursements, credit_ledger_entries)
-- =============================================================================

CREATE TABLE landlord_bank_accounts (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    boarding_house_id       UUID,
    is_demo                 BOOLEAN         NOT NULL DEFAULT FALSE,
    bank_bin                VARCHAR(12)     NOT NULL,
    bank_name               VARCHAR(64)     NOT NULL,
    account_number          VARCHAR(34)     NOT NULL,
    account_holder_name     VARCHAR(128)    NOT NULL,
    primary_provider        VARCHAR(20)     NOT NULL DEFAULT 'NONE_MANUAL',
    polling_cursor          VARCHAR(128),
    last_polled_at          TIMESTAMPTZ,
    is_active               BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_lba_landlord_bin_acc UNIQUE (landlord_id, bank_bin, account_number),
    CONSTRAINT uq_lba_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_lba_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_lba_bh_landlord_demo FOREIGN KEY (boarding_house_id, landlord_id, is_demo)
        REFERENCES boarding_houses (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_lba_provider CHECK (primary_provider IN ('SEPAY_V2', 'CASSO_V3', 'NONE_MANUAL'))
);

-- P0-4.1: Raw incoming provider notifications (NOT confirmed money; preserves invalid/duplicate payloads)
CREATE TABLE incoming_payment_events (
    id                                  UUID            PRIMARY KEY,
    landlord_id                         UUID            NOT NULL,
    landlord_bank_account_id            UUID,
    is_demo                             BOOLEAN         NOT NULL DEFAULT FALSE,
    provider                            VARCHAR(20)     NOT NULL,
    provider_event_id                   VARCHAR(128)    NOT NULL,
    external_tx_id                      VARCHAR(128),
    bank_transaction_reference          VARCHAR(128),
    received_at                         TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    signature_verified                  BOOLEAN         NOT NULL DEFAULT FALSE,
    payload_sha256                      CHAR(64)        NOT NULL,
    raw_payload_json                    JSONB           NOT NULL,
    processing_status                   VARCHAR(24)     NOT NULL DEFAULT 'RECEIVED',
    processing_attempts                 SMALLINT        NOT NULL DEFAULT 0,
    processed_at                        TIMESTAMPTZ,
    canonical_payment_transaction_id    UUID,
    last_error                          TEXT,
    created_at                          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_incoming_provider_event UNIQUE (provider, provider_event_id),
    CONSTRAINT uq_ipe_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_ipe_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_ipe_lba_landlord_demo FOREIGN KEY (landlord_bank_account_id, landlord_id, is_demo)
        REFERENCES landlord_bank_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_ipe_provider CHECK (provider IN ('SEPAY_V2', 'CASSO_V3', 'DEMO_SANDBOX')),
    CONSTRAINT chk_ipe_demo_provider CHECK (
        (provider = 'DEMO_SANDBOX' AND is_demo = TRUE)
        OR (provider <> 'DEMO_SANDBOX' AND is_demo = FALSE)
    ),
    CONSTRAINT chk_ipe_status CHECK (processing_status IN (
        'RECEIVED', 'VERIFIED', 'PROCESSED', 'DUPLICATE', 'MANUAL_REVIEW', 'REJECTED', 'FAILED'
    )),
    CONSTRAINT chk_ipe_attempts CHECK (processing_attempts >= 0)
);

CREATE INDEX idx_ipe_provider_status ON incoming_payment_events (provider, processing_status, received_at);

-- P0-4.2: Actual inbound money received (Webhook, Polling, Manual Landlord Receipt, or Demo Sandbox)
CREATE TABLE payment_transactions (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    tenant_account_id               UUID,
    landlord_bank_account_id        UUID,
    source_event_id                 UUID,
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    payment_method                  VARCHAR(28)     NOT NULL,
    provider                        VARCHAR(32)     NOT NULL,
    destination_bank_account        VARCHAR(34)     NOT NULL,
    external_tx_id                  VARCHAR(128)    NOT NULL,
    bank_transaction_reference      VARCHAR(128),
    amount                          NUMERIC(15, 0)  NOT NULL,
    -- Controlled denormalization: net active allocations (SUM(allocations) - SUM(reversals))
    allocated_total                 NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    overpayment_credited_total      NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    transfer_content                TEXT,
    status                          VARCHAR(24)     NOT NULL,
    occurred_at                     TIMESTAMPTZ     NOT NULL,
    verified_by                     UUID            REFERENCES users (id) ON DELETE RESTRICT,
    reversal_reason                 TEXT,
    version                         BIGINT          NOT NULL DEFAULT 0,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ptx_provider_acct_ext UNIQUE (provider, destination_bank_account, external_tx_id),
    CONSTRAINT uq_ptx_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_ptx_landlord_demo FOREIGN KEY (landlord_id, is_demo)
        REFERENCES landlords (id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_ptx_ta_landlord_demo FOREIGN KEY (tenant_account_id, landlord_id, is_demo)
        REFERENCES tenant_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_ptx_lba_landlord_demo FOREIGN KEY (landlord_bank_account_id, landlord_id, is_demo)
        REFERENCES landlord_bank_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_ptx_event_landlord_demo FOREIGN KEY (source_event_id, landlord_id, is_demo)
        REFERENCES incoming_payment_events (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_ptx_method CHECK (payment_method IN (
        'VIETQR_AUTO', 'BANK_TRANSFER_MANUAL', 'CASH', 'DEMO_SIMULATED'
    )),
    CONSTRAINT chk_ptx_provider CHECK (provider IN (
        'SEPAY_V2', 'CASSO_V3', 'MANUAL_LANDLORD', 'DEMO_SANDBOX'
    )),
    -- P1-12: Strict Demo vs Production transaction firewall
    CONSTRAINT chk_ptx_demo_firewall CHECK (
        (is_demo = TRUE AND provider = 'DEMO_SANDBOX' AND payment_method = 'DEMO_SIMULATED')
        OR (is_demo = FALSE AND provider <> 'DEMO_SANDBOX' AND payment_method <> 'DEMO_SIMULATED')
    ),
    CONSTRAINT chk_ptx_status CHECK (status IN (
        'UNMATCHED', 'MANUAL_REVIEW', 'VERIFIED', 'PARTIALLY_ALLOCATED', 'FULLY_ALLOCATED', 'REVERSED'
    )),
    CONSTRAINT chk_ptx_verified_before_alloc CHECK (
        status NOT IN ('UNMATCHED', 'MANUAL_REVIEW')
        OR (allocated_total = 0 AND overpayment_credited_total = 0)
    ),
    CONSTRAINT chk_ptx_amounts CHECK (
        amount > 0
        AND allocated_total >= 0
        AND overpayment_credited_total >= 0
        AND (allocated_total + overpayment_credited_total) <= amount
    )
);

ALTER TABLE incoming_payment_events
    ADD CONSTRAINT fk_ipe_canonical_ptx_landlord_demo
    FOREIGN KEY (canonical_payment_transaction_id, landlord_id, is_demo)
    REFERENCES payment_transactions (id, landlord_id, is_demo) ON DELETE RESTRICT;

CREATE INDEX idx_ptx_bank_status ON payment_transactions (landlord_bank_account_id, status, occurred_at DESC);
CREATE INDEX idx_ptx_cross_provider_ref ON payment_transactions (destination_bank_account, bank_transaction_reference)
    WHERE bank_transaction_reference IS NOT NULL;

CREATE TABLE tenant_payment_reports (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    invoice_id              UUID            NOT NULL,
    submitted_by            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    reported_amount         NUMERIC(15, 0)  NOT NULL,
    transfer_note           TEXT,
    proof_image_id          UUID,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'SUBMITTED',
    matched_payment_tx_id   UUID,
    reviewed_by             UUID            REFERENCES users (id) ON DELETE RESTRICT,
    review_note             TEXT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_tpr_invoice_landlord FOREIGN KEY (invoice_id, landlord_id)
        REFERENCES invoices (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_tpr_image_landlord FOREIGN KEY (proof_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_tpr_ptx_landlord FOREIGN KEY (matched_payment_tx_id)
        REFERENCES payment_transactions (id) ON DELETE RESTRICT,
    CONSTRAINT chk_tpr_amount CHECK (reported_amount > 0),
    CONSTRAINT chk_tpr_status CHECK (status IN ('SUBMITTED', 'MATCHED', 'REJECTED'))
);

-- P0-4.4 & P0-4.5: Strictly append-only, positive-only PaymentAllocation targeting XOR(Invoice, Posted DEBIT_NOTE)
-- with TenantAccount + Landlord + Demo composite isolation!
CREATE TABLE payment_allocations (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    tenant_account_id           UUID            NOT NULL,
    is_demo                     BOOLEAN         NOT NULL DEFAULT FALSE,
    payment_transaction_id      UUID            NOT NULL,
    invoice_id                  UUID,
    invoice_adjustment_id       UUID,
    target_adjustment_type      VARCHAR(20),
    allocated_amount            NUMERIC(15, 0)  NOT NULL,
    idempotency_key             VARCHAR(100)    NOT NULL UNIQUE,
    allocated_by                UUID            REFERENCES users (id) ON DELETE RESTRICT,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_pa_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_pa_ptx_landlord_demo FOREIGN KEY (payment_transaction_id, landlord_id, is_demo)
        REFERENCES payment_transactions (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_pa_invoice_ta_landlord_demo FOREIGN KEY (invoice_id, tenant_account_id, landlord_id, is_demo)
        REFERENCES invoices (id, tenant_account_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_pa_debit_adj_ta_landlord_demo FOREIGN KEY (
        invoice_adjustment_id, tenant_account_id, landlord_id, is_demo, target_adjustment_type
    ) REFERENCES invoice_adjustments (
        id, tenant_account_id, landlord_id, is_demo, adjustment_type
    ) ON DELETE RESTRICT,
    -- P0-4.5: Explicit XOR target; NEVER allows targeting a CREDIT_NOTE!
    CONSTRAINT chk_pa_xor_receivable_target CHECK (
        (invoice_id IS NOT NULL AND invoice_adjustment_id IS NULL AND target_adjustment_type IS NULL)
        OR (invoice_id IS NULL AND invoice_adjustment_id IS NOT NULL AND target_adjustment_type = 'DEBIT_NOTE')
    ),
    -- P0-4.4: Positive values ONLY
    CONSTRAINT chk_pa_positive_only CHECK (allocated_amount > 0)
);

CREATE INDEX idx_pa_ptx ON payment_allocations (payment_transaction_id);
CREATE INDEX idx_pa_invoice ON payment_allocations (invoice_id) WHERE invoice_id IS NOT NULL;
CREATE INDEX idx_pa_adjustment ON payment_allocations (invoice_adjustment_id) WHERE invoice_adjustment_id IS NOT NULL;

-- P0-4.4: Separate append-only payment_allocation_reversals (supports partial reversals without mutating allocations)
CREATE TABLE payment_allocation_reversals (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    is_demo                 BOOLEAN         NOT NULL DEFAULT FALSE,
    original_allocation_id  UUID            NOT NULL,
    reversal_amount         NUMERIC(15, 0)  NOT NULL,
    reason                  TEXT            NOT NULL,
    actor_id                UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    idempotency_key         VARCHAR(100)    NOT NULL UNIQUE,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_par_alloc_landlord_demo FOREIGN KEY (original_allocation_id, landlord_id, is_demo)
        REFERENCES payment_allocations (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_par_positive_amount CHECK (reversal_amount > 0),
    CONSTRAINT chk_par_reason_non_empty CHECK (LENGTH(BTRIM(reason)) > 0)
);

CREATE INDEX idx_par_original_alloc ON payment_allocation_reversals (original_allocation_id);

-- P0-4.3: Outgoing money lifecycle (Credit Refund, Security Deposit Refund, Other Authorized Payout)
CREATE TABLE payment_disbursements (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    tenant_account_id               UUID            NOT NULL,
    contract_id                     UUID,
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    destination_account_reference   VARCHAR(200)    NOT NULL,
    payout_type                     VARCHAR(32)     NOT NULL,
    amount                          NUMERIC(15, 0)  NOT NULL,
    status                          VARCHAR(20)     NOT NULL DEFAULT 'REQUESTED',
    idempotency_key                 VARCHAR(100)    NOT NULL UNIQUE,
    requested_by                    UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    approved_by                     UUID            REFERENCES users (id) ON DELETE RESTRICT,
    approved_at                     TIMESTAMPTZ,
    submitted_at                    TIMESTAMPTZ,
    completed_at                    TIMESTAMPTZ,
    external_payout_reference       VARCHAR(128),
    evidence_image_id               UUID,
    failure_reason                  TEXT,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_pd_id_landlord_demo UNIQUE (id, landlord_id, is_demo),
    CONSTRAINT fk_pd_ta_landlord_demo FOREIGN KEY (tenant_account_id, landlord_id, is_demo)
        REFERENCES tenant_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_pd_contract_landlord FOREIGN KEY (contract_id, landlord_id)
        REFERENCES contracts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_pd_image_landlord FOREIGN KEY (evidence_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_pd_payout_type CHECK (payout_type IN (
        'TENANT_CREDIT_REFUND', 'SECURITY_DEPOSIT_REFUND', 'OTHER_AUTHORIZED_PAYOUT'
    )),
    CONSTRAINT chk_pd_deposit_requires_contract CHECK (
        payout_type <> 'SECURITY_DEPOSIT_REFUND' OR contract_id IS NOT NULL
    ),
    CONSTRAINT chk_pd_amount CHECK (amount > 0),
    CONSTRAINT chk_pd_status CHECK (status IN (
        'REQUESTED', 'APPROVED', 'SUBMITTED', 'SUCCEEDED', 'FAILED', 'CANCELLED'
    )),
    CONSTRAINT chk_pd_completed_evidence CHECK (
        status <> 'SUCCEEDED'
        OR (completed_at IS NOT NULL AND approved_by IS NOT NULL AND external_payout_reference IS NOT NULL)
    )
);

ALTER TABLE deposit_transactions
    ADD CONSTRAINT fk_dep_disbursement_landlord
    FOREIGN KEY (disbursement_id)
    REFERENCES payment_disbursements (id) ON DELETE RESTRICT;

CREATE INDEX idx_pd_status_ta ON payment_disbursements (status, tenant_account_id, created_at DESC);

CREATE TABLE credit_ledger_entries (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL,
    tenant_account_id       UUID            NOT NULL,
    is_demo                 BOOLEAN         NOT NULL DEFAULT FALSE,
    entry_type              VARCHAR(40)     NOT NULL,
    signed_amount           NUMERIC(15, 0)  NOT NULL,
    balance_after           NUMERIC(15, 0)  NOT NULL,
    related_invoice_id      UUID,
    related_adjustment_id   UUID,
    related_payment_tx_id   UUID,
    disbursement_id         UUID,
    reverses_entry_id       UUID            REFERENCES credit_ledger_entries (id) ON DELETE RESTRICT,
    idempotency_key         VARCHAR(100)    NOT NULL UNIQUE,
    reason                  TEXT            NOT NULL,
    actor_id                UUID            REFERENCES users (id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_cle_ta_landlord_demo FOREIGN KEY (tenant_account_id, landlord_id, is_demo)
        REFERENCES tenant_accounts (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_cle_invoice_ta_landlord_demo FOREIGN KEY (related_invoice_id, tenant_account_id, landlord_id, is_demo)
        REFERENCES invoices (id, tenant_account_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_cle_adj_landlord FOREIGN KEY (related_adjustment_id, landlord_id)
        REFERENCES invoice_adjustments (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_cle_ptx_landlord_demo FOREIGN KEY (related_payment_tx_id, landlord_id, is_demo)
        REFERENCES payment_transactions (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_cle_disbursement_landlord_demo FOREIGN KEY (disbursement_id, landlord_id, is_demo)
        REFERENCES payment_disbursements (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_cle_type CHECK (entry_type IN (
        'PAYMENT_OVERPAYMENT_CREDIT', 'INVOICE_ADJUSTMENT_CREDIT',
        'CREDIT_APPLIED_TO_INVOICE', 'CREDIT_APPLIED_TO_DEBIT_NOTE',
        'CREDIT_REFUND', 'CREDIT_APPLICATION_REVERSAL', 'CREDIT_SOURCE_REVERSAL'
    )),
    CONSTRAINT chk_cle_sign_and_balance CHECK (
        balance_after >= 0
        AND (
            (entry_type IN ('PAYMENT_OVERPAYMENT_CREDIT', 'INVOICE_ADJUSTMENT_CREDIT', 'CREDIT_APPLICATION_REVERSAL') AND signed_amount > 0)
            OR (entry_type IN ('CREDIT_APPLIED_TO_INVOICE', 'CREDIT_APPLIED_TO_DEBIT_NOTE', 'CREDIT_REFUND', 'CREDIT_SOURCE_REVERSAL') AND signed_amount < 0)
        )
    ),
    -- P0-4.3: A final CREDIT_REFUND ledger entry MUST link to a payment_disbursements record
    CONSTRAINT chk_cle_refund_requires_disbursement CHECK (
        entry_type <> 'CREDIT_REFUND' OR disbursement_id IS NOT NULL
    )
);

CREATE UNIQUE INDEX uq_cle_one_refund_per_disbursement
    ON credit_ledger_entries (disbursement_id) WHERE disbursement_id IS NOT NULL AND entry_type = 'CREDIT_REFUND';
CREATE INDEX idx_cle_ta_created ON credit_ledger_entries (tenant_account_id, created_at DESC);

-- =============================================================================
-- 9. MAINTENANCE MODULE (5 tables: maintenance_requests, maintenance_work_logs,
--    maintenance_costs, maintenance_cost_settlements, maintenance_attachments)
-- =============================================================================

CREATE TABLE maintenance_requests (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    boarding_house_id               UUID            NOT NULL,
    room_id                         UUID,
    contract_id                     UUID            NOT NULL,
    tenant_id                       UUID            NOT NULL,
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    reported_by                     UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    location_type                   VARCHAR(20)     NOT NULL,
    category                        VARCHAR(24)     NOT NULL,
    title                           VARCHAR(200)    NOT NULL,
    description                     TEXT            NOT NULL,
    preferred_appointment_note      TEXT,
    reported_priority               VARCHAR(16)     NOT NULL,
    assessed_priority               VARCHAR(16)     NOT NULL,
    status                          VARCHAR(20)     NOT NULL DEFAULT 'SUBMITTED',
    assigned_technician             VARCHAR(150),
    landlord_note                   TEXT,
    status_reason                   TEXT,
    reported_at                     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    acknowledged_at                 TIMESTAMPTZ,
    scheduled_at                    TIMESTAMPTZ,
    resolved_at                     TIMESTAMPTZ,
    closed_at                       TIMESTAMPTZ,
    updated_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_mrq_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_mrq_bh_landlord_demo FOREIGN KEY (boarding_house_id, landlord_id, is_demo)
        REFERENCES boarding_houses (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_mrq_room_bh_landlord_demo FOREIGN KEY (room_id, boarding_house_id, landlord_id, is_demo)
        REFERENCES rooms (id, boarding_house_id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT fk_mrq_contract_bh_landlord FOREIGN KEY (contract_id, boarding_house_id, landlord_id)
        REFERENCES contracts (id, boarding_house_id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mrq_tenant_landlord_demo FOREIGN KEY (tenant_id, landlord_id, is_demo)
        REFERENCES tenants (id, landlord_id, is_demo) ON DELETE RESTRICT,
    CONSTRAINT chk_mrq_location_room CHECK (
        (location_type = 'ROOM' AND room_id IS NOT NULL)
        OR (location_type = 'COMMON_AREA' AND room_id IS NULL)
    ),
    CONSTRAINT chk_mrq_category CHECK (category IN ('ELECTRICAL', 'PLUMBING', 'STRUCTURAL', 'APPLIANCE', 'OTHER')),
    CONSTRAINT chk_mrq_rep_prio CHECK (reported_priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW')),
    CONSTRAINT chk_mrq_ass_prio CHECK (assessed_priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW')),
    CONSTRAINT chk_mrq_status CHECK (status IN (
        'SUBMITTED', 'ACKNOWLEDGED', 'IN_PROGRESS', 'WAITING_PARTS',
        'WAITING_TENANT', 'RESOLVED', 'CLOSED', 'REJECTED', 'CANCELLED'
    )),
    CONSTRAINT chk_mrq_reason_required CHECK (
        status NOT IN ('REJECTED', 'CANCELLED')
        OR (status_reason IS NOT NULL AND LENGTH(BTRIM(status_reason)) > 0)
    )
);

CREATE INDEX idx_maint_bh_status_prio
    ON maintenance_requests (boarding_house_id, status, assessed_priority, reported_at DESC);

CREATE TABLE maintenance_work_logs (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    request_id          UUID            NOT NULL,
    log_type            VARCHAR(24)     NOT NULL DEFAULT 'REPAIR_ACTIVITY',
    from_status         VARCHAR(20),
    to_status           VARCHAR(20),
    actor_id            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    work_description    TEXT            NOT NULL,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    repair_result       TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_mwl_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_mwl_request_landlord FOREIGN KEY (request_id, landlord_id)
        REFERENCES maintenance_requests (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mwl_type CHECK (log_type IN ('STATUS_TRANSITION', 'INSPECTION', 'REPAIR_ACTIVITY')),
    CONSTRAINT chk_mwl_times CHECK (completed_at IS NULL OR started_at IS NULL OR completed_at >= started_at)
);

CREATE INDEX idx_mwl_request_created ON maintenance_work_logs (request_id, created_at);

CREATE TABLE maintenance_costs (
    id                                  UUID            PRIMARY KEY,
    landlord_id                         UUID            NOT NULL,
    request_id                          UUID            NOT NULL,
    cost_category                       VARCHAR(32)     NOT NULL,
    description                         TEXT            NOT NULL,
    amount                              NUMERIC(15, 0)  NOT NULL,
    responsibility_type                 VARCHAR(32)     NOT NULL DEFAULT 'UNDETERMINED',
    approved_tenant_amount              NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    -- Controlled denormalization updated under FOR UPDATE lock on maintenance_costs (P1-10)
    settled_tenant_amount               NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    contractual_basis_note              TEXT,
    evidence_image_id                   UUID,
    landlord_confirmed_tenant_fault     BOOLEAN         NOT NULL DEFAULT FALSE,
    landlord_approved_by                UUID            REFERENCES users (id) ON DELETE RESTRICT,
    landlord_approved_at                TIMESTAMPTZ,
    tenant_notified_at                  TIMESTAMPTZ,
    recorded_by                         UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    recorded_at                         TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_mc_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT fk_mc_request_landlord FOREIGN KEY (request_id, landlord_id)
        REFERENCES maintenance_requests (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mc_evidence_image_landlord FOREIGN KEY (evidence_image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mc_category CHECK (cost_category IN ('PARTS', 'LABOR', 'EXTERNAL_CONTRACTOR', 'OTHER')),
    CONSTRAINT chk_mc_resp CHECK (responsibility_type IN (
        'LANDLORD_RESPONSIBILITY', 'TENANT_RESPONSIBILITY', 'WARRANTY_OR_THIRD_PARTY', 'UNDETERMINED'
    )),
    -- P1-10: Prevents settling more than approved_tenant_amount (no double-collection across Deposit + Debit Note!)
    CONSTRAINT chk_mc_amounts_and_cap CHECK (
        amount >= 0
        AND approved_tenant_amount >= 0
        AND approved_tenant_amount <= amount
        AND settled_tenant_amount >= 0
        AND settled_tenant_amount <= approved_tenant_amount
    ),
    CONSTRAINT chk_mc_tenant_responsibility_approval CHECK (
        approved_tenant_amount = 0
        OR (
            responsibility_type = 'TENANT_RESPONSIBILITY'
            AND landlord_confirmed_tenant_fault = TRUE
            AND contractual_basis_note IS NOT NULL
            AND LENGTH(BTRIM(contractual_basis_note)) > 0
            AND evidence_image_id IS NOT NULL
            AND landlord_approved_by IS NOT NULL
            AND landlord_approved_at IS NOT NULL
            AND tenant_notified_at IS NOT NULL
        )
    )
);

-- P1-10: Dedicated MaintenanceCostSettlement preventing double collection across DepositTransaction & Debit Note
CREATE TABLE maintenance_cost_settlements (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    maintenance_cost_id         UUID            NOT NULL,
    settlement_type             VARCHAR(32)     NOT NULL,
    -- Signed: positive for settlement, negative for reversal referencing reverses_settlement_id
    amount                      NUMERIC(15, 0)  NOT NULL,
    deposit_transaction_id      UUID,
    invoice_adjustment_id       UUID,
    target_adjustment_type      VARCHAR(20),
    reverses_settlement_id      UUID            REFERENCES maintenance_cost_settlements (id) ON DELETE RESTRICT,
    approval_reference          VARCHAR(120)    NOT NULL,
    actor_id                    UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    idempotency_key             VARCHAR(100)    NOT NULL UNIQUE,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_mcs_cost_landlord FOREIGN KEY (maintenance_cost_id, landlord_id)
        REFERENCES maintenance_costs (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mcs_deposit_tx_landlord FOREIGN KEY (deposit_transaction_id, landlord_id)
        REFERENCES deposit_transactions (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mcs_debit_adj_landlord FOREIGN KEY (invoice_adjustment_id, landlord_id)
        REFERENCES invoice_adjustments (id, landlord_id) ON DELETE RESTRICT,
    -- P1-10: Exactly ONE settlement target (DepositTransaction XOR Posted Debit Note)
    CONSTRAINT chk_mcs_xor_target CHECK (
        (
            settlement_type IN ('DEPOSIT_DEDUCTION', 'DEPOSIT_DEDUCTION_REVERSAL')
            AND deposit_transaction_id IS NOT NULL
            AND invoice_adjustment_id IS NULL
            AND target_adjustment_type IS NULL
        )
        OR (
            settlement_type IN ('DEBIT_NOTE_CHARGE', 'DEBIT_NOTE_REVERSAL')
            AND deposit_transaction_id IS NULL
            AND invoice_adjustment_id IS NOT NULL
            AND target_adjustment_type = 'DEBIT_NOTE'
        )
    ),
    CONSTRAINT chk_mcs_sign_convention CHECK (
        (settlement_type IN ('DEPOSIT_DEDUCTION', 'DEBIT_NOTE_CHARGE') AND amount > 0 AND reverses_settlement_id IS NULL)
        OR (settlement_type IN ('DEPOSIT_DEDUCTION_REVERSAL', 'DEBIT_NOTE_REVERSAL') AND amount < 0 AND reverses_settlement_id IS NOT NULL)
    )
);

CREATE INDEX idx_mcs_cost ON maintenance_cost_settlements (maintenance_cost_id, created_at);

CREATE TABLE maintenance_attachments (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            NOT NULL,
    request_id          UUID            NOT NULL,
    work_log_id         UUID,
    cost_id             UUID,
    image_id            UUID            NOT NULL,
    attachment_stage    VARCHAR(24)     NOT NULL,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_ma_req_img_stage UNIQUE (request_id, image_id, attachment_stage),
    CONSTRAINT fk_ma_request_landlord FOREIGN KEY (request_id, landlord_id)
        REFERENCES maintenance_requests (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ma_work_log_landlord FOREIGN KEY (work_log_id, landlord_id)
        REFERENCES maintenance_work_logs (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ma_cost_landlord FOREIGN KEY (cost_id, landlord_id)
        REFERENCES maintenance_costs (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ma_image_landlord FOREIGN KEY (image_id, landlord_id)
        REFERENCES image_metadata (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_ma_stage CHECK (attachment_stage IN (
        'INCIDENT_ORIGINAL', 'BEFORE_REPAIR', 'AFTER_REPAIR', 'REOPEN_EVIDENCE', 'COST_RECEIPT'
    ))
);

-- =============================================================================
-- 10. NOTIFICATION MODULE (2 tables: notifications, notification_outbox)
--     & AUDIT MODULE (1 table: audit_logs)
-- =============================================================================

CREATE TABLE notifications (
    id                  UUID            PRIMARY KEY,
    recipient_user_id   UUID            NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    boarding_house_id   UUID            REFERENCES boarding_houses (id) ON DELETE CASCADE,
    category            VARCHAR(32)     NOT NULL,
    priority            VARCHAR(16)     NOT NULL DEFAULT 'NORMAL',
    title               VARCHAR(200)    NOT NULL,
    message             TEXT            NOT NULL,
    reference_type      VARCHAR(48),
    reference_id        UUID,
    read_at             TIMESTAMPTZ,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_notif_priority CHECK (priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW'))
);

CREATE INDEX idx_notifications_user_unread
    ON notifications (recipient_user_id, read_at, priority, created_at DESC);

CREATE TABLE notification_outbox (
    id                  UUID            PRIMARY KEY,
    recipient_user_id   UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    channel             VARCHAR(20)     NOT NULL,
    priority            VARCHAR(16)     NOT NULL,
    subject             VARCHAR(200)    NOT NULL,
    payload_json        JSONB           NOT NULL,
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    worker_claim_id     VARCHAR(64),
    locked_at           TIMESTAMPTZ,
    lease_expires_at    TIMESTAMPTZ,
    attempt_count       SMALLINT        NOT NULL DEFAULT 0,
    max_attempts        SMALLINT        NOT NULL DEFAULT 5,
    next_attempt_at     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    last_error          TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_notif_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'DELIVERY_FAILED')),
    CONSTRAINT chk_notif_outbox_prio CHECK (priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW'))
);

CREATE INDEX idx_notif_outbox_claimable
    ON notification_outbox (priority, next_attempt_at, lease_expires_at)
    WHERE status IN ('PENDING', 'PROCESSING');

CREATE TABLE audit_logs (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            REFERENCES landlords (id) ON DELETE RESTRICT,
    boarding_house_id   UUID            REFERENCES boarding_houses (id) ON DELETE RESTRICT,
    actor_id            UUID            REFERENCES users (id) ON DELETE RESTRICT,
    actor_role          VARCHAR(32)     NOT NULL,
    action              VARCHAR(80)     NOT NULL,
    entity_type         VARCHAR(64)     NOT NULL,
    entity_id           UUID            NOT NULL,
    old_value_json      JSONB,
    new_value_json      JSONB,
    reason              TEXT,
    correlation_id      VARCHAR(64)     NOT NULL,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_entity_lookup ON audit_logs (landlord_id, entity_type, entity_id, created_at DESC);
CREATE INDEX idx_audit_logs_correlation ON audit_logs (correlation_id);

-- =============================================================================
-- 11. DATABASE TRIGGERS FOR APPEND-ONLY LEDGERS, IMMUTABILITY & STATE SYNC
-- =============================================================================

-- 11.1 Generic Append-Only Ledger Protection (P1-15)
CREATE OR REPLACE FUNCTION fn_prevent_append_only_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Table % is strictly append-only; % operation is prohibited.', TG_TABLE_NAME, TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_audit_logs_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_credit_ledger_entries_append_only
    BEFORE UPDATE OR DELETE ON credit_ledger_entries
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_deposit_transactions_append_only
    BEFORE UPDATE OR DELETE ON deposit_transactions
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_payment_allocations_append_only
    BEFORE UPDATE OR DELETE ON payment_allocations
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_payment_allocation_reversals_append_only
    BEFORE UPDATE OR DELETE ON payment_allocation_reversals
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_maintenance_work_logs_append_only
    BEFORE UPDATE OR DELETE ON maintenance_work_logs
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_maintenance_cost_settlements_append_only
    BEFORE UPDATE OR DELETE ON maintenance_cost_settlements
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

-- 11.2 Protect Reversal Over-Allocation on payment_allocation_reversals (P0-4.4)
CREATE OR REPLACE FUNCTION fn_guard_allocation_reversal_cap()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_orig_amount   NUMERIC(15, 0);
    v_reversed_sum  NUMERIC(15, 0);
BEGIN
    -- Lock parent allocation row context via its payment_transaction or row lock
    SELECT allocated_amount INTO v_orig_amount
    FROM payment_allocations
    WHERE id = NEW.original_allocation_id
    FOR SHARE;

    SELECT COALESCE(SUM(reversal_amount), 0) INTO v_reversed_sum
    FROM payment_allocation_reversals
    WHERE original_allocation_id = NEW.original_allocation_id;

    IF v_reversed_sum + NEW.reversal_amount > v_orig_amount THEN
        RAISE EXCEPTION 'Reversal total (% + %) exceeds original allocation %.',
            v_reversed_sum, NEW.reversal_amount, v_orig_amount
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_guard_allocation_reversal_cap
    BEFORE INSERT ON payment_allocation_reversals
    FOR EACH ROW EXECUTE FUNCTION fn_guard_allocation_reversal_cap();

-- 11.3 Protect Incoming Payment Events Immutable Raw Payload & Identity (P0-4.1)
CREATE OR REPLACE FUNCTION fn_protect_incoming_payment_events()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Cannot delete incoming_payment_events %.', OLD.id USING ERRCODE = '55000';
    END IF;

    IF NEW.provider <> OLD.provider
       OR NEW.provider_event_id <> OLD.provider_event_id
       OR NEW.payload_sha256 <> OLD.payload_sha256
       OR NEW.raw_payload_json IS DISTINCT FROM OLD.raw_payload_json THEN
        RAISE EXCEPTION 'Raw payload and event identity of incoming_payment_events % are immutable.', OLD.id
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_incoming_payment_events
    BEFORE UPDATE OR DELETE ON incoming_payment_events
    FOR EACH ROW EXECUTE FUNCTION fn_protect_incoming_payment_events();

-- 11.4 Protect Succeeded Payment Disbursements (P0-4.3 & P1-15)
CREATE OR REPLACE FUNCTION fn_protect_completed_disbursements()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Payment disbursement % cannot be deleted.', OLD.id USING ERRCODE = '55000';
    END IF;

    IF OLD.status = 'SUCCEEDED' THEN
        RAISE EXCEPTION 'Completed payment disbursement % (SUCCEEDED) is immutable.', OLD.id
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_completed_disbursements
    BEFORE UPDATE OR DELETE ON payment_disbursements
    FOR EACH ROW EXECUTE FUNCTION fn_protect_completed_disbursements();

-- 11.5 Protect Issued Invoices & Historical Snapshots (P0-5.1, P1-9.1, P1-9.3, P1-15)
CREATE OR REPLACE FUNCTION fn_protect_issued_invoices()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' AND OLD.invoice_status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Cannot delete non-DRAFT invoice % (status=%).', OLD.id, OLD.invoice_status
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.invoice_status <> 'DRAFT' THEN
        -- Once ISSUED/VOIDED/SUPERSEDED, core identity & snapshot are frozen forever
        IF NEW.original_gross_total <> OLD.original_gross_total
           OR (OLD.financial_snapshot_json IS NOT NULL AND NEW.financial_snapshot_json IS DISTINCT FROM OLD.financial_snapshot_json)
           OR NEW.contract_id <> OLD.contract_id
           OR NEW.room_id <> OLD.room_id
           OR NEW.tenant_account_id <> OLD.tenant_account_id
           OR NEW.billing_period <> OLD.billing_period
           OR NEW.invoice_type <> OLD.invoice_type THEN
            RAISE EXCEPTION 'Immutable core fields or snapshot of issued invoice % cannot be altered.', OLD.id
                USING ERRCODE = '55000';
        END IF;

        -- Cannot revert back to DRAFT; terminal VOIDED/SUPERSEDED cannot change status
        IF NEW.invoice_status = 'DRAFT' OR (OLD.invoice_status IN ('VOIDED', 'SUPERSEDED') AND NEW.invoice_status <> OLD.invoice_status) THEN
            RAISE EXCEPTION 'Invalid status transition % -> % on invoice %.', OLD.invoice_status, NEW.invoice_status, OLD.id
                USING ERRCODE = '55000';
        END IF;

        -- Paid or partially paid invoice cannot transition to VOIDED or SUPERSEDED
        IF NEW.invoice_status IN ('VOIDED', 'SUPERSEDED') AND (OLD.cash_allocated + OLD.credit_applied) > 0 THEN
            RAISE EXCEPTION 'Settled/partially-settled invoice % must remain ISSUED and use InvoiceAdjustment.', OLD.id
                USING ERRCODE = '55000';
        END IF;
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_issued_invoices
    BEFORE UPDATE OR DELETE ON invoices
    FOR EACH ROW EXECUTE FUNCTION fn_protect_issued_invoices();

-- 11.6 Protect Invoice Lines Once Parent Invoice Leaves DRAFT (P1-9.2)
CREATE OR REPLACE FUNCTION fn_protect_issued_invoice_lines()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_status VARCHAR(20);
BEGIN
    SELECT invoice_status INTO v_status
    FROM invoices
    WHERE id = COALESCE(OLD.invoice_id, NEW.invoice_id);

    IF v_status IS NOT NULL AND v_status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Cannot % lines of non-DRAFT invoice (status=%).', TG_OP, v_status
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_issued_invoice_lines
    BEFORE INSERT OR UPDATE OR DELETE ON invoice_lines
    FOR EACH ROW EXECUTE FUNCTION fn_protect_issued_invoice_lines();

-- 11.7 Protect Posted Invoice Adjustments & Enforce Debit Note Settlement Updates Only (P0-5.4, P1-15)
CREATE OR REPLACE FUNCTION fn_protect_posted_invoice_adjustments()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' AND OLD.status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Cannot delete non-DRAFT invoice adjustment % (status=%).', OLD.id, OLD.status
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.status = 'POSTED' THEN
        -- Once POSTED: status, amount, type, target invoice, reason, and code are strictly immutable!
        -- Only debit_cash_allocated, debit_credit_applied, and debit_payment_status on a DEBIT_NOTE may advance via PaymentAllocation.
        IF NEW.status <> 'POSTED'
           OR NEW.original_invoice_id <> OLD.original_invoice_id
           OR NEW.adjustment_type <> OLD.adjustment_type
           OR NEW.difference_amount <> OLD.difference_amount
           OR NEW.adjustment_code <> OLD.adjustment_code
           OR NEW.reason <> OLD.reason
           OR (OLD.adjustment_type = 'CREDIT_NOTE' AND (
               NEW.debit_cash_allocated <> OLD.debit_cash_allocated
               OR NEW.debit_credit_applied <> OLD.debit_credit_applied
               OR NEW.debit_payment_status <> OLD.debit_payment_status
           )) THEN
            RAISE EXCEPTION 'Posted invoice adjustment % is immutable; create a reversal adjustment instead.', OLD.id
                USING ERRCODE = '55000';
        END IF;
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.status = 'CANCELLED' THEN
        RAISE EXCEPTION 'Cancelled invoice adjustment % is terminal.', OLD.id USING ERRCODE = '55000';
    END IF;

    -- PaymentAllocation can only allocate against a POSTED DEBIT_NOTE (enforced when updating debit_cash_allocated)
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_posted_invoice_adjustments
    BEFORE UPDATE OR DELETE ON invoice_adjustments
    FOR EACH ROW EXECUTE FUNCTION fn_protect_posted_invoice_adjustments();

-- Ensure PaymentAllocation targeting a DEBIT_NOTE verifies that the DEBIT_NOTE is POSTED
CREATE OR REPLACE FUNCTION fn_verify_allocation_target_posted()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_inv_status VARCHAR(20);
    v_adj_status VARCHAR(20);
BEGIN
    IF NEW.invoice_id IS NOT NULL THEN
        SELECT invoice_status INTO v_inv_status FROM invoices WHERE id = NEW.invoice_id;
        IF v_inv_status <> 'ISSUED' THEN
            RAISE EXCEPTION 'PaymentAllocation can only target an ISSUED invoice (got %).', v_inv_status
                USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.invoice_adjustment_id IS NOT NULL THEN
        SELECT status INTO v_adj_status FROM invoice_adjustments WHERE id = NEW.invoice_adjustment_id;
        IF v_adj_status <> 'POSTED' THEN
            RAISE EXCEPTION 'PaymentAllocation can only target a POSTED DEBIT_NOTE (got %).', v_adj_status
                USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_verify_allocation_target_posted
    BEFORE INSERT ON payment_allocations
    FOR EACH ROW EXECUTE FUNCTION fn_verify_allocation_target_posted();

-- 11.8 Protect Committed Image Metadata & Derived Variant Rules (P1-14)
CREATE OR REPLACE FUNCTION fn_protect_committed_images()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_parent_variant VARCHAR(20);
BEGIN
    IF TG_OP = 'INSERT' OR TG_OP = 'UPDATE' THEN
        IF NEW.parent_original_image_id IS NOT NULL THEN
            SELECT image_variant INTO v_parent_variant
            FROM image_metadata
            WHERE id = NEW.parent_original_image_id;
            IF v_parent_variant <> 'ORIGINAL' THEN
                RAISE EXCEPTION 'Derived image % must reference an ORIGINAL parent image.', NEW.id
                    USING ERRCODE = '23514';
            END IF;
        END IF;
    END IF;

    IF TG_OP = 'DELETE' AND OLD.storage_status = 'COMMITTED' THEN
        RAISE EXCEPTION 'Committed business evidence image % cannot be deleted.', OLD.id
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        -- Prevent cleanup from claiming an UPLOADING image whose upload lease is still valid!
        IF OLD.storage_status = 'UPLOADING' AND NEW.storage_status = 'DELETING'
           AND OLD.upload_lease_expires_at > NOW() THEN
            RAISE EXCEPTION 'Cannot claim UPLOADING image % for cleanup while upload lease is active (expires %).',
                OLD.id, OLD.upload_lease_expires_at
                USING ERRCODE = '55000';
        END IF;

        -- Committed evidence cannot transition to DELETING/DELETED or mutate object key / hash
        IF OLD.storage_status = 'COMMITTED' AND (
            NEW.storage_status <> 'COMMITTED'
            OR NEW.image_key <> OLD.image_key
            OR NEW.image_sha256 <> OLD.image_sha256
        ) THEN
            RAISE EXCEPTION 'Committed image % metadata (status/key/sha256) is immutable.', OLD.id
                USING ERRCODE = '55000';
        END IF;
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_committed_images
    BEFORE INSERT OR UPDATE OR DELETE ON image_metadata
    FOR EACH ROW EXECUTE FUNCTION fn_protect_committed_images();

-- 11.9 Terminal Maintenance Request Immutability (MR-12)
CREATE OR REPLACE FUNCTION fn_protect_terminal_maintenance_requests()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Maintenance request % cannot be hard-deleted (MR-12).', OLD.id
            USING ERRCODE = '55000';
    END IF;

    IF OLD.status IN ('CLOSED', 'REJECTED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Terminal maintenance request % (status=%) is immutable (MR-12).', OLD.id, OLD.status
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_protect_terminal_maintenance_requests
    BEFORE UPDATE OR DELETE ON maintenance_requests
    FOR EACH ROW EXECUTE FUNCTION fn_protect_terminal_maintenance_requests();

-- 11.10 Bidirectional Deferred Constraint Trigger for Room <-> Contract Physical Possession (P0-7 & P1-15)
-- Runs at COMMIT (or SET CONSTRAINTS IMMEDIATE) in BOTH directions (rooms changes AND contracts changes)
-- so multi-statement ActivateContractUseCase / CompleteMoveOutUseCase transactions can update both tables
-- in canonical lock order while guaranteeing the final committed state never contradicts physical occupancy!
CREATE OR REPLACE FUNCTION fn_verify_room_contract_bidirectional_state()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    v_room_id               UUID;
    v_room_status           VARCHAR(20);
    v_has_unreturned_poss   BOOLEAN;
BEGIN
    IF TG_TABLE_NAME = 'rooms' THEN
        v_room_id := NEW.id;
    ELSE
        v_room_id := NEW.room_id;
    END IF;

    SELECT status INTO v_room_status FROM rooms WHERE id = v_room_id;

    -- Physical possession exists if ANY contract has moved in (actual_move_in_at IS NOT NULL)
    -- and has NOT completed physical move-out handover (actual_move_out_at IS NULL),
    -- including anACTIVE contract OR an ENDED/TERMINATED contract still awaiting handover (overstay)!
    SELECT EXISTS (
        SELECT 1
        FROM contracts c
        WHERE c.room_id = v_room_id
          AND c.actual_move_in_at IS NOT NULL
          AND c.actual_move_out_at IS NULL
    ) INTO v_has_unreturned_poss;

    IF v_has_unreturned_poss AND v_room_status <> 'OCCUPIED' THEN
        RAISE EXCEPTION 'Room % must be OCCUPIED (found %) while physical occupancy / incomplete move-out handover exists.',
            v_room_id, v_room_status
            USING ERRCODE = '23514';
    END IF;

    IF NOT v_has_unreturned_poss AND v_room_status = 'OCCUPIED' THEN
        RAISE EXCEPTION 'Room % cannot be OCCUPIED without an active physical occupancy contract.',
            v_room_id
            USING ERRCODE = '23514';
    END IF;

    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_room_state_matches_contract
    AFTER INSERT OR UPDATE OF status ON rooms
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_verify_room_contract_bidirectional_state();

CREATE CONSTRAINT TRIGGER trg_contract_state_matches_room
    AFTER INSERT OR UPDATE OF status, actual_move_in_at, actual_move_out_at, room_id ON contracts
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_verify_room_contract_bidirectional_state();

-- =============================================================================
-- 12. LEAST-PRIVILEGE RUNTIME APPLICATION ROLE GRANTS & REVOCATIONS (P1-15)
--     Note: Idempotently configures sbh_app if the role exists on the cluster,
--     so disposable test containers without pre-created roles also migrate cleanly,
--     while environments with sbh_app enforce strict privilege separation.
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'sbh_app') THEN
        EXECUTE 'GRANT USAGE ON SCHEMA public TO sbh_app';
        EXECUTE 'GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO sbh_app';
        -- Strictly revoke UPDATE, DELETE, TRUNCATE on append-only ledgers and audit trail
        EXECUTE 'REVOKE UPDATE, DELETE, TRUNCATE ON TABLE
            audit_logs,
            credit_ledger_entries,
            deposit_transactions,
            payment_allocations,
            payment_allocation_reversals,
            maintenance_work_logs,
            maintenance_cost_settlements
        FROM sbh_app';
        -- Revoke DELETE and TRUNCATE on permanent financial & evidence records
        EXECUTE 'REVOKE DELETE, TRUNCATE ON TABLE
            incoming_payment_events,
            payment_transactions,
            payment_disbursements,
            image_metadata,
            maintenance_requests
        FROM sbh_app';
        -- Revoke TRUNCATE across every table in public schema
        EXECUTE 'REVOKE TRUNCATE ON ALL TABLES IN SCHEMA public FROM sbh_app';
    END IF;
END;
$$;
