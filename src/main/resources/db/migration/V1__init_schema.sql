-- =============================================================================
-- Smart Boarding House - Flyway Initial Schema Migration (V1)
-- Target Engine : PostgreSQL 16.x
-- Managed By    : Flyway 12.4.0 (Hibernate ddl-auto = validate)
-- Rules Covered : BR-01..BR-38, MR-01..MR-12, ARCH-01..ARCH-10
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- =============================================================================
-- 1. AUTH MODULE (users, refresh_tokens)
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
    CONSTRAINT chk_users_role CHECK (system_role IN ('LANDLORD', 'TENANT')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT chk_users_failed_attempts CHECK (failed_login_attempts >= 0)
);

CREATE UNIQUE INDEX uq_users_login_lower ON users (LOWER(login_identifier));

CREATE TABLE refresh_tokens (
    id                  UUID            PRIMARY KEY,
    user_id             UUID            NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash          CHAR(64)        NOT NULL UNIQUE,
    token_family_id     UUID            NOT NULL,
    expires_at          TIMESTAMPTZ     NOT NULL,
    revoked_at          TIMESTAMPTZ,
    replaced_by_hash    CHAR(64),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (token_family_id);
CREATE INDEX idx_refresh_tokens_user_active ON refresh_tokens (user_id, expires_at) WHERE revoked_at IS NULL;

-- =============================================================================
-- 2. TECHNICAL MEDIA MODULE (image_metadata)
-- =============================================================================

CREATE TABLE image_metadata (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    bucket_name                 VARCHAR(100)    NOT NULL,
    image_key                   VARCHAR(512)    NOT NULL UNIQUE,
    image_sha256                CHAR(64),
    content_type                VARCHAR(100)    NOT NULL,
    file_size                   BIGINT,
    storage_status              VARCHAR(20)     NOT NULL DEFAULT 'UPLOADING',
    image_variant               VARCHAR(20)     NOT NULL DEFAULT 'ORIGINAL',
    parent_original_image_id    UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    upload_lease_expires_at     TIMESTAMPTZ     NOT NULL,
    cleanup_claimed_by          VARCHAR(64),
    cleanup_claimed_at          TIMESTAMPTZ,
    deleted_at                  TIMESTAMPTZ,
    uploaded_by                 UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    uploaded_at                 TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_image_metadata_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT chk_image_storage_status CHECK (storage_status IN ('UPLOADING', 'COMMITTED', 'DELETING', 'DELETED')),
    CONSTRAINT chk_image_variant CHECK (image_variant IN ('ORIGINAL', 'PROCESSED_ROI')),
    CONSTRAINT chk_image_content_type CHECK (content_type IN (
        'image/jpeg', 'image/png', 'image/webp', 'application/pdf', 'video/mp4', 'video/webm'
    )),
    CONSTRAINT chk_image_committed_integrity CHECK (
        storage_status <> 'COMMITTED'
        OR (image_sha256 IS NOT NULL AND file_size IS NOT NULL AND file_size > 0)
    ),
    CONSTRAINT chk_image_roi_parent CHECK (
        image_variant <> 'PROCESSED_ROI' OR parent_original_image_id IS NOT NULL
    )
);

CREATE INDEX idx_orphan_media_cleanup ON image_metadata (upload_lease_expires_at)
    WHERE storage_status = 'UPLOADING';

-- =============================================================================
-- 3. PROPERTY MODULE (boarding_houses, rooms, meters, utility_tariffs, master_utility_bills)
-- =============================================================================

CREATE TABLE boarding_houses (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    name                            VARCHAR(150)    NOT NULL,
    address                         TEXT            NOT NULL,
    billing_day                     SMALLINT        NOT NULL DEFAULT 25,
    due_day_offset                  SMALLINT        NOT NULL DEFAULT 10,
    proration_method                VARCHAR(32)     NOT NULL DEFAULT 'ACTUAL_CALENDAR_DAYS',
    rounding_mode                   VARCHAR(32)     NOT NULL DEFAULT 'HALF_UP_1_VND',
    ai_confidence_threshold         NUMERIC(4, 3)   NOT NULL DEFAULT 0.950,
    auto_approve_landlord_readings  BOOLEAN         NOT NULL DEFAULT TRUE,
    emergency_contact_phone         VARCHAR(30),
    is_demo                         BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_boarding_houses_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT chk_bh_billing_day CHECK (billing_day BETWEEN 1 AND 28),
    CONSTRAINT chk_bh_due_offset CHECK (due_day_offset BETWEEN 1 AND 30),
    CONSTRAINT chk_bh_proration CHECK (proration_method IN ('ACTUAL_CALENDAR_DAYS', 'FIXED_30_DAYS')),
    CONSTRAINT chk_bh_rounding CHECK (rounding_mode IN ('HALF_UP_1_VND', 'HALF_UP_1000_VND')),
    CONSTRAINT chk_bh_ai_threshold CHECK (ai_confidence_threshold >= 0.500 AND ai_confidence_threshold <= 1.000)
);

CREATE INDEX idx_boarding_houses_landlord ON boarding_houses (landlord_id);

CREATE TABLE rooms (
    id                  UUID            PRIMARY KEY,
    boarding_house_id   UUID            NOT NULL REFERENCES boarding_houses (id) ON DELETE RESTRICT,
    code                VARCHAR(32)     NOT NULL,
    floor_label         VARCHAR(32),
    base_monthly_rent   NUMERIC(15, 0)  NOT NULL,
    max_occupants       SMALLINT        NOT NULL DEFAULT 4,
    status              VARCHAR(20)     NOT NULL DEFAULT 'AVAILABLE',
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_rooms_id_bh UNIQUE (id, boarding_house_id),
    CONSTRAINT uq_rooms_bh_code UNIQUE (boarding_house_id, code),
    CONSTRAINT chk_rooms_rent CHECK (base_monthly_rent >= 0),
    CONSTRAINT chk_rooms_max_occ CHECK (max_occupants >= 1),
    CONSTRAINT chk_rooms_status CHECK (status IN ('AVAILABLE', 'OCCUPIED', 'MAINTENANCE'))
);

CREATE TABLE meters (
    id                  UUID            PRIMARY KEY,
    boarding_house_id   UUID            NOT NULL REFERENCES boarding_houses (id) ON DELETE RESTRICT,
    meter_type          VARCHAR(20)     NOT NULL,
    serial_number       VARCHAR(64)     NOT NULL,
    max_digits          SMALLINT        NOT NULL DEFAULT 5,
    status              VARCHAR(20)     NOT NULL DEFAULT 'IN_STOCK',
    notes               TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_meters_id_bh UNIQUE (id, boarding_house_id),
    CONSTRAINT uq_meters_bh_type_serial UNIQUE (boarding_house_id, meter_type, serial_number),
    CONSTRAINT chk_meters_type CHECK (meter_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_meters_digits CHECK (max_digits BETWEEN 4 AND 10),
    CONSTRAINT chk_meters_status CHECK (status IN ('IN_STOCK', 'INSTALLED', 'FAULTY', 'RETIRED'))
);

CREATE TABLE utility_tariffs (
    id                  UUID            PRIMARY KEY,
    boarding_house_id   UUID            NOT NULL REFERENCES boarding_houses (id) ON DELETE RESTRICT,
    utility_type        VARCHAR(20)     NOT NULL,
    version_no          INTEGER         NOT NULL,
    pricing_method      VARCHAR(40)     NOT NULL,
    vat_rate            NUMERIC(5, 4)   NOT NULL DEFAULT 0.0800,
    legal_decision_ref  VARCHAR(120),
    effective_from      DATE            NOT NULL,
    effective_to        DATE,
    created_by          UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tariff_bh_type_ver UNIQUE (boarding_house_id, utility_type, version_no),
    CONSTRAINT chk_tariff_utility_type CHECK (utility_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_tariff_version CHECK (version_no >= 1),
    CONSTRAINT chk_tariff_pricing_method CHECK (pricing_method IN (
        'REGULATED_RENTAL_ELECTRICITY', 'PROGRESSIVE_TIERED', 'FLAT', 'WATER_FLAT', 'WATER_TIERED'
    )),
    CONSTRAINT chk_tariff_vat CHECK (vat_rate >= 0 AND vat_rate <= 1),
    CONSTRAINT chk_tariff_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ex_tariff_effective_daterange EXCLUDE USING gist (
        boarding_house_id WITH =,
        utility_type WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
    )
);

CREATE TABLE utility_tariff_tiers (
    id              UUID            PRIMARY KEY,
    tariff_id       UUID            NOT NULL REFERENCES utility_tariffs (id) ON DELETE CASCADE,
    tier_order      SMALLINT        NOT NULL,
    from_unit       NUMERIC(12, 2)  NOT NULL,
    to_unit         NUMERIC(12, 2),
    unit_price      NUMERIC(15, 2)  NOT NULL,
    CONSTRAINT uq_tariff_tier_order UNIQUE (tariff_id, tier_order),
    CONSTRAINT chk_tier_order CHECK (tier_order >= 1),
    CONSTRAINT chk_tier_bounds CHECK (from_unit >= 0 AND (to_unit IS NULL OR to_unit > from_unit)),
    CONSTRAINT chk_tier_price CHECK (unit_price >= 0)
);

CREATE TABLE master_utility_bills (
    id                      UUID            PRIMARY KEY,
    boarding_house_id       UUID            NOT NULL REFERENCES boarding_houses (id) ON DELETE RESTRICT,
    utility_type            VARCHAR(20)     NOT NULL,
    billing_period          CHAR(7)         NOT NULL,
    period_start            DATE            NOT NULL,
    period_end              DATE            NOT NULL,
    total_consumption       NUMERIC(12, 2)  NOT NULL,
    subtotal_before_vat     NUMERIC(15, 0)  NOT NULL,
    vat_amount              NUMERIC(15, 0)  NOT NULL,
    total_amount            NUMERIC(15, 0)  NOT NULL,
    allocated_room_amount   NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    bill_image_id           UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    recorded_by             UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_master_bill_bh_type_period UNIQUE (boarding_house_id, utility_type, billing_period),
    CONSTRAINT chk_master_bill_type CHECK (utility_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_master_bill_period_fmt CHECK (billing_period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT chk_master_bill_dates CHECK (period_end >= period_start),
    CONSTRAINT chk_master_bill_amounts CHECK (
        total_consumption >= 0
        AND subtotal_before_vat >= 0
        AND vat_amount >= 0
        AND total_amount = subtotal_before_vat + vat_amount
        AND allocated_room_amount >= 0
    )
);

-- =============================================================================
-- 4. CONTRACT MODULE (tenants, tenant_accounts, contracts, contract_occupants)
-- =============================================================================

CREATE TABLE tenants (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    user_id                     UUID            REFERENCES users (id) ON DELETE RESTRICT,
    full_name                   VARCHAR(150)    NOT NULL,
    phone                       VARCHAR(30),
    national_id_ciphertext      TEXT,
    national_id_masked          VARCHAR(20),
    encryption_key_version      SMALLINT,
    privacy_notice_version      VARCHAR(32),
    consented_at                TIMESTAMPTZ,
    pseudonymized_at            TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tenants_id_landlord UNIQUE (id, landlord_id)
);

CREATE INDEX idx_tenants_landlord ON tenants (landlord_id);
CREATE INDEX idx_tenants_user ON tenants (user_id) WHERE user_id IS NOT NULL;

CREATE TABLE tenant_accounts (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    primary_tenant_id       UUID            NOT NULL,
    cached_credit_balance   NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tenant_accounts_id_landlord UNIQUE (id, landlord_id),
    CONSTRAINT uq_tenant_accounts_landlord_tenant UNIQUE (landlord_id, primary_tenant_id),
    CONSTRAINT fk_ta_primary_tenant_landlord FOREIGN KEY (primary_tenant_id, landlord_id)
        REFERENCES tenants (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_ta_credit_non_negative CHECK (cached_credit_balance >= 0)
);

CREATE TABLE contracts (
    id                                  UUID            PRIMARY KEY,
    landlord_id                         UUID            NOT NULL,
    boarding_house_id                   UUID            NOT NULL,
    room_id                             UUID            NOT NULL,
    primary_tenant_account_id           UUID            NOT NULL,
    previous_contract_id                UUID            UNIQUE REFERENCES contracts (id) ON DELETE RESTRICT,
    start_date                          DATE            NOT NULL,
    original_end_date                   DATE            NOT NULL,
    effective_end_date                  DATE            NOT NULL,
    agreed_monthly_rent                 NUMERIC(15, 0)  NOT NULL,
    agreed_deposit_amount               NUMERIC(15, 0)  NOT NULL,
    fixed_service_fees_json             JSONB           NOT NULL DEFAULT '[]'::jsonb,
    occupancy_category                  VARCHAR(32)     NOT NULL DEFAULT 'UNCONFIGURED',
    electricity_supply_contract_type    VARCHAR(40)     NOT NULL DEFAULT 'LANDLORD_MASTER_METER_RESIDENTIAL',
    quota_eligibility_status            VARCHAR(40)     NOT NULL DEFAULT 'REQUIRES_LANDLORD_VERIFICATION',
    early_termination_notice_days       SMALLINT        NOT NULL DEFAULT 30,
    status                              VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    activated_at                        TIMESTAMPTZ,
    handover_completed_at               TIMESTAMPTZ,
    created_at                          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contracts_id_room_ta UNIQUE (id, room_id, primary_tenant_account_id),
    CONSTRAINT uq_contracts_id_bh_landlord UNIQUE (id, boarding_house_id, landlord_id),
    CONSTRAINT fk_contracts_bh_landlord FOREIGN KEY (boarding_house_id, landlord_id)
        REFERENCES boarding_houses (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_contracts_room_bh FOREIGN KEY (room_id, boarding_house_id)
        REFERENCES rooms (id, boarding_house_id) ON DELETE RESTRICT,
    CONSTRAINT fk_contracts_ta_landlord FOREIGN KEY (primary_tenant_account_id, landlord_id)
        REFERENCES tenant_accounts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_contracts_dates CHECK (original_end_date >= start_date AND effective_end_date >= start_date),
    CONSTRAINT chk_contracts_amounts CHECK (agreed_monthly_rent >= 0 AND agreed_deposit_amount >= 0),
    CONSTRAINT chk_contracts_occ_cat CHECK (occupancy_category IN ('HOUSEHOLD', 'STUDENT_WORKER_SHARED', 'UNCONFIGURED')),
    CONSTRAINT chk_contracts_elec_supply CHECK (electricity_supply_contract_type IN (
        'DIRECT_UTILITY_CONTRACT', 'LANDLORD_MASTER_METER_RESIDENTIAL', 'NON_RESIDENTIAL_OTHER'
    )),
    CONSTRAINT chk_contracts_quota_status CHECK (quota_eligibility_status IN (
        'INDEPENDENT_HOUSEHOLD_QUOTA', 'PROPORTIONAL_DECLARATION_QUOTA',
        'UNDECLARED_UNDER_12M_TIER_2', 'REQUIRES_LANDLORD_VERIFICATION'
    )),
    CONSTRAINT chk_contracts_status CHECK (status IN ('DRAFT', 'ACTIVE', 'ENDED', 'TERMINATED', 'CANCELLED')),
    CONSTRAINT chk_contracts_closed_handover CHECK (
        status NOT IN ('ENDED', 'TERMINATED') OR handover_completed_at IS NOT NULL
    ),
    CONSTRAINT ex_active_contract_daterange EXCLUDE USING gist (
        room_id WITH =,
        daterange(start_date, effective_end_date, '[]') WITH &&
    ) WHERE (status = 'ACTIVE')
);

CREATE UNIQUE INDEX uq_active_contract_per_room ON contracts (room_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_contracts_expiry_scan ON contracts (effective_end_date, boarding_house_id) WHERE status = 'ACTIVE';

CREATE TABLE contract_occupants (
    id                                          UUID            PRIMARY KEY,
    contract_id                                 UUID            NOT NULL REFERENCES contracts (id) ON DELETE RESTRICT,
    tenant_id                                   UUID            NOT NULL REFERENCES tenants (id) ON DELETE RESTRICT,
    occupant_role                               VARCHAR(24)     NOT NULL,
    residency_status                            VARCHAR(32)     NOT NULL DEFAULT 'UNVERIFIED',
    residency_verified_at                       TIMESTAMPTZ,
    declared_to_supplier_at                     TIMESTAMPTZ,
    electricity_supplier_declaration_reference  VARCHAR(120),
    is_quota_eligible                           BOOLEAN         NOT NULL DEFAULT FALSE,
    moved_in_at                                 DATE,
    moved_out_at                                DATE,
    created_at                                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_contract_occupant UNIQUE (contract_id, tenant_id),
    CONSTRAINT chk_occupant_role CHECK (occupant_role IN ('PRIMARY_BILLING', 'CO_OCCUPANT')),
    CONSTRAINT chk_occupant_quota_evidence CHECK (
        NOT is_quota_eligible
        OR (residency_verified_at IS NOT NULL AND declared_to_supplier_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_primary_occupant_per_contract
    ON contract_occupants (contract_id) WHERE occupant_role = 'PRIMARY_BILLING';

-- =============================================================================
-- 5. METERING MODULE (meter_installations, meter_readings, ai_processing_outbox)
-- =============================================================================

CREATE TABLE meter_installations (
    id                  UUID            PRIMARY KEY,
    boarding_house_id   UUID            NOT NULL,
    room_id             UUID            NOT NULL,
    meter_id            UUID            NOT NULL,
    meter_type          VARCHAR(20)     NOT NULL,
    installed_at        TIMESTAMPTZ     NOT NULL,
    initial_reading     NUMERIC(12, 2)  NOT NULL,
    initial_image_id    UUID            NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    install_reason      TEXT,
    installed_by        UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    removed_at          TIMESTAMPTZ,
    final_reading       NUMERIC(12, 2),
    final_image_id      UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    removal_reason      TEXT,
    removed_by          UUID            REFERENCES users (id) ON DELETE RESTRICT,
    status              VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_mi_room_bh FOREIGN KEY (room_id, boarding_house_id)
        REFERENCES rooms (id, boarding_house_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mi_meter_bh FOREIGN KEY (meter_id, boarding_house_id)
        REFERENCES meters (id, boarding_house_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mi_meter_type CHECK (meter_type IN ('ELECTRICITY', 'WATER')),
    CONSTRAINT chk_mi_status CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT chk_mi_readings CHECK (initial_reading >= 0 AND (final_reading IS NULL OR final_reading >= initial_reading)),
    CONSTRAINT chk_mi_dates CHECK (removed_at IS NULL OR removed_at > installed_at),
    CONSTRAINT chk_mi_closed_evidence CHECK (
        status = 'ACTIVE'
        OR (removed_at IS NOT NULL AND final_reading IS NOT NULL AND final_image_id IS NOT NULL AND removal_reason IS NOT NULL)
    ),
    CONSTRAINT ex_meter_install_room_time EXCLUDE USING gist (
        room_id WITH =,
        meter_type WITH =,
        tstzrange(installed_at, removed_at, '[)') WITH &&
    ),
    CONSTRAINT ex_meter_install_meter_time EXCLUDE USING gist (
        meter_id WITH =,
        tstzrange(installed_at, removed_at, '[)') WITH &&
    )
);

CREATE UNIQUE INDEX uq_active_install_room_type
    ON meter_installations (room_id, meter_type) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX uq_active_install_meter
    ON meter_installations (meter_id) WHERE status = 'ACTIVE';

CREATE TABLE meter_readings (
    id                          UUID            PRIMARY KEY,
    meter_installation_id       UUID            NOT NULL REFERENCES meter_installations (id) ON DELETE RESTRICT,
    billing_period              CHAR(7)         NOT NULL,
    reading_type                VARCHAR(32)     NOT NULL,
    previous_reading_snapshot   NUMERIC(12, 2)  NOT NULL,
    raw_ai_reading              NUMERIC(12, 2),
    reading_value               NUMERIC(12, 2),
    confidence_score            NUMERIC(4, 3),
    original_image_id           UUID            NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    roi_image_id                UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    review_flags                JSONB           NOT NULL DEFAULT '[]'::jsonb,
    manual_override_reason      TEXT,
    status                      VARCHAR(20)     NOT NULL DEFAULT 'SUBMITTED',
    superseded_by_id            UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    submitted_by                UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    submitted_at                TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    reviewed_by                 UUID            REFERENCES users (id) ON DELETE RESTRICT,
    reviewed_at                 TIMESTAMPTZ,
    CONSTRAINT chk_mr_period_fmt CHECK (billing_period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT chk_mr_reading_type CHECK (reading_type IN (
        'INSTALLATION_INITIAL', 'MOVE_IN_HANDOVER', 'MONTHLY_CYCLE', 'INSTALLATION_FINAL', 'MOVE_OUT_HANDOVER'
    )),
    CONSTRAINT chk_mr_status CHECK (status IN (
        'SUBMITTED', 'AI_VERIFIED', 'PENDING_REVIEW', 'APPROVED', 'REJECTED', 'SUPERSEDED'
    )),
    CONSTRAINT chk_mr_prev_non_neg CHECK (previous_reading_snapshot >= 0),
    CONSTRAINT chk_mr_confidence CHECK (confidence_score IS NULL OR (confidence_score >= 0 AND confidence_score <= 1)),
    CONSTRAINT chk_mr_approved_monotonic CHECK (
        status <> 'APPROVED'
        OR (reading_value IS NOT NULL AND reading_value >= previous_reading_snapshot)
    ),
    CONSTRAINT chk_mr_manual_reason CHECK (
        status <> 'APPROVED'
        OR raw_ai_reading IS NULL
        OR reading_value = raw_ai_reading
        OR (manual_override_reason IS NOT NULL AND LENGTH(BTRIM(manual_override_reason)) > 0)
    )
);

CREATE UNIQUE INDEX uq_approved_reading_install_cycle
    ON meter_readings (meter_installation_id, billing_period, reading_type)
    WHERE status = 'APPROVED';

CREATE TABLE ai_processing_outbox (
    id                  UUID            PRIMARY KEY,
    meter_reading_id    UUID            NOT NULL UNIQUE REFERENCES meter_readings (id) ON DELETE RESTRICT,
    idempotency_key     VARCHAR(100)    NOT NULL UNIQUE,
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    worker_claim_id     VARCHAR(64),
    locked_at           TIMESTAMPTZ,
    lease_expires_at    TIMESTAMPTZ,
    attempt_count       SMALLINT        NOT NULL DEFAULT 0,
    max_attempts        SMALLINT        NOT NULL DEFAULT 3,
    next_run_at         TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    last_error          TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_ai_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED_FALLBACK')),
    CONSTRAINT chk_ai_outbox_attempts CHECK (attempt_count >= 0 AND max_attempts >= 1)
);

CREATE INDEX idx_ai_outbox_claimable
    ON ai_processing_outbox (next_run_at, lease_expires_at)
    WHERE status IN ('PENDING', 'PROCESSING');

-- =============================================================================
-- 6. HANDOVERS & MAINTENANCE EXTENSION (supporting M2 & M1)
-- =============================================================================

CREATE TABLE handovers (
    id                      UUID            PRIMARY KEY,
    contract_id             UUID            NOT NULL REFERENCES contracts (id) ON DELETE RESTRICT,
    handover_type           VARCHAR(20)     NOT NULL,
    handover_date           DATE            NOT NULL,
    electricity_reading_id  UUID            NOT NULL REFERENCES meter_readings (id) ON DELETE RESTRICT,
    water_reading_id        UUID            NOT NULL REFERENCES meter_readings (id) ON DELETE RESTRICT,
    notes                   TEXT,
    confirmed_by            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    confirmed_at            TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_handover_contract_type UNIQUE (contract_id, handover_type),
    CONSTRAINT chk_handover_type CHECK (handover_type IN ('MOVE_IN', 'MOVE_OUT'))
);

CREATE TABLE handover_images (
    handover_id     UUID    NOT NULL REFERENCES handovers (id) ON DELETE RESTRICT,
    image_id        UUID    NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    PRIMARY KEY (handover_id, image_id)
);

CREATE TABLE maintenance_requests (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL,
    boarding_house_id               UUID            NOT NULL,
    room_id                         UUID,
    contract_id                     UUID            NOT NULL REFERENCES contracts (id) ON DELETE RESTRICT,
    tenant_id                       UUID            NOT NULL,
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
    CONSTRAINT fk_mr_bh_landlord FOREIGN KEY (boarding_house_id, landlord_id)
        REFERENCES boarding_houses (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mr_room_bh FOREIGN KEY (room_id, boarding_house_id)
        REFERENCES rooms (id, boarding_house_id) ON DELETE RESTRICT,
    CONSTRAINT fk_mr_tenant_landlord FOREIGN KEY (tenant_id, landlord_id)
        REFERENCES tenants (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_mr_location_room CHECK (
        (location_type = 'ROOM' AND room_id IS NOT NULL)
        OR (location_type = 'COMMON_AREA' AND room_id IS NULL)
    ),
    CONSTRAINT chk_mr_category CHECK (category IN ('ELECTRICAL', 'PLUMBING', 'STRUCTURAL', 'APPLIANCE', 'OTHER')),
    CONSTRAINT chk_mr_rep_prio CHECK (reported_priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW')),
    CONSTRAINT chk_mr_ass_prio CHECK (assessed_priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW')),
    CONSTRAINT chk_mr_lifecycle_status CHECK (status IN (
        'SUBMITTED', 'ACKNOWLEDGED', 'IN_PROGRESS', 'WAITING_PARTS',
        'WAITING_TENANT', 'RESOLVED', 'CLOSED', 'REJECTED', 'CANCELLED'
    )),
    CONSTRAINT chk_mr_reason_required CHECK (
        status NOT IN ('REJECTED', 'CANCELLED')
        OR (status_reason IS NOT NULL AND LENGTH(BTRIM(status_reason)) > 0)
    )
);

CREATE INDEX idx_maint_emergency_dashboard
    ON maintenance_requests (landlord_id, assessed_priority, reported_at DESC)
    WHERE status NOT IN ('CLOSED', 'REJECTED', 'CANCELLED');

CREATE TABLE maintenance_status_events (
    id              UUID            PRIMARY KEY,
    request_id      UUID            NOT NULL REFERENCES maintenance_requests (id) ON DELETE RESTRICT,
    from_status     VARCHAR(20),
    to_status       VARCHAR(20)     NOT NULL,
    actor_id        UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    reason_or_note  TEXT,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE TABLE maintenance_work_logs (
    id                  UUID            PRIMARY KEY,
    request_id          UUID            NOT NULL REFERENCES maintenance_requests (id) ON DELETE RESTRICT,
    actor_id            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    work_description    TEXT            NOT NULL,
    started_at          TIMESTAMPTZ,
    completed_at        TIMESTAMPTZ,
    repair_result       TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_work_log_times CHECK (completed_at IS NULL OR started_at IS NULL OR completed_at >= started_at)
);

CREATE TABLE maintenance_costs (
    id                                  UUID            PRIMARY KEY,
    request_id                          UUID            NOT NULL REFERENCES maintenance_requests (id) ON DELETE RESTRICT,
    cost_category                       VARCHAR(32)     NOT NULL,
    description                         TEXT            NOT NULL,
    amount                              NUMERIC(15, 0)  NOT NULL,
    responsibility_type                 VARCHAR(32)     NOT NULL DEFAULT 'UNDETERMINED',
    contractual_basis_note              TEXT,
    landlord_confirmed_tenant_fault     BOOLEAN         NOT NULL DEFAULT FALSE,
    tenant_notified_at                  TIMESTAMPTZ,
    billing_transfer_status             VARCHAR(36)     NOT NULL DEFAULT 'NOT_APPLICABLE',
    recorded_by                         UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    recorded_at                         TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_mc_category CHECK (cost_category IN ('PARTS', 'LABOR', 'EXTERNAL_CONTRACTOR', 'OTHER')),
    CONSTRAINT chk_mc_amount CHECK (amount >= 0),
    CONSTRAINT chk_mc_resp CHECK (responsibility_type IN (
        'LANDLORD_RESPONSIBILITY', 'POTENTIAL_TENANT_FAULT', 'WARRANTY_OR_THIRD_PARTY', 'UNDETERMINED'
    )),
    CONSTRAINT chk_mc_transfer_status CHECK (billing_transfer_status IN (
        'NOT_APPLICABLE', 'PENDING_APPROVAL', 'TRANSFERRED_TO_DRAFT_INVOICE'
    )),
    CONSTRAINT chk_mc_approved_tenant_charge CHECK (
        billing_transfer_status <> 'TRANSFERRED_TO_DRAFT_INVOICE'
        OR (
            responsibility_type = 'POTENTIAL_TENANT_FAULT'
            AND landlord_confirmed_tenant_fault = TRUE
            AND contractual_basis_note IS NOT NULL
            AND tenant_notified_at IS NOT NULL
        )
    )
);

CREATE TABLE maintenance_request_media (
    request_id      UUID            NOT NULL REFERENCES maintenance_requests (id) ON DELETE RESTRICT,
    image_id        UUID            NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    media_stage     VARCHAR(24)     NOT NULL,
    PRIMARY KEY (request_id, image_id),
    CONSTRAINT chk_mrm_stage CHECK (media_stage IN ('INCIDENT_INITIAL', 'BEFORE_REPAIR', 'AFTER_REPAIR', 'REOPEN_EVIDENCE'))
);

CREATE TABLE maintenance_work_log_media (
    work_log_id     UUID    NOT NULL REFERENCES maintenance_work_logs (id) ON DELETE RESTRICT,
    image_id        UUID    NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    PRIMARY KEY (work_log_id, image_id)
);

CREATE TABLE maintenance_cost_media (
    cost_id         UUID    NOT NULL REFERENCES maintenance_costs (id) ON DELETE RESTRICT,
    image_id        UUID    NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    PRIMARY KEY (cost_id, image_id)
);

-- =============================================================================
-- 7. BILLING, DEPOSIT LEDGER & DISPUTE MODULES
-- =============================================================================

CREATE TABLE invoices (
    id                              UUID            PRIMARY KEY,
    contract_id                     UUID            NOT NULL,
    room_id                         UUID            NOT NULL,
    tenant_account_id               UUID            NOT NULL,
    billing_period                  CHAR(7)         NOT NULL,
    period_start                    DATE            NOT NULL,
    period_end                      DATE            NOT NULL,
    calendar_days_in_month          SMALLINT        NOT NULL,
    chargeable_days                 SMALLINT        NOT NULL,
    issue_date                      DATE,
    published_at                    TIMESTAMPTZ,
    due_date                        DATE,
    original_gross_total            NUMERIC(15, 0)  NOT NULL,
    posted_debit_notes              NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    posted_credit_notes             NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    cash_allocated                  NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    credit_applied                  NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    settled_excess_transferred      NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    invoice_status                  VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    payment_status                  VARCHAR(20)     NOT NULL DEFAULT 'UNPAID',
    vietqr_reference                VARCHAR(32)     UNIQUE,
    replaces_invoice_id             UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    calculation_snapshot            JSONB,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_invoices_contract_room_ta FOREIGN KEY (contract_id, room_id, tenant_account_id)
        REFERENCES contracts (id, room_id, primary_tenant_account_id) ON DELETE RESTRICT,
    CONSTRAINT chk_inv_period_fmt CHECK (billing_period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT chk_inv_dates CHECK (period_end >= period_start),
    CONSTRAINT chk_inv_cal_days CHECK (calendar_days_in_month BETWEEN 28 AND 31),
    CONSTRAINT chk_inv_chg_days CHECK (chargeable_days >= 1 AND chargeable_days <= calendar_days_in_month),
    CONSTRAINT chk_inv_status CHECK (invoice_status IN ('DRAFT', 'ISSUED', 'VOIDED', 'SUPERSEDED')),
    CONSTRAINT chk_inv_pay_status CHECK (payment_status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID')),
    CONSTRAINT chk_inv_amounts_non_neg CHECK (
        original_gross_total >= 0
        AND posted_debit_notes >= 0
        AND posted_credit_notes >= 0
        AND cash_allocated >= 0
        AND credit_applied >= 0
        AND settled_excess_transferred >= 0
    ),
    CONSTRAINT chk_inv_adjusted_obligation_non_neg CHECK (
        original_gross_total + posted_debit_notes - posted_credit_notes >= 0
    ),
    CONSTRAINT chk_inv_issued_snapshot CHECK (
        invoice_status = 'DRAFT'
        OR (calculation_snapshot IS NOT NULL AND issue_date IS NOT NULL AND due_date IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_active_invoice_contract_period
    ON invoices (contract_id, billing_period)
    WHERE invoice_status IN ('DRAFT', 'ISSUED');

CREATE INDEX idx_invoices_overdue_scan
    ON invoices (due_date, contract_id)
    WHERE invoice_status = 'ISSUED' AND payment_status IN ('UNPAID', 'PARTIALLY_PAID');

CREATE TABLE invoice_lines (
    id                      UUID            PRIMARY KEY,
    invoice_id              UUID            NOT NULL REFERENCES invoices (id) ON DELETE CASCADE,
    line_order              SMALLINT        NOT NULL,
    line_type               VARCHAR(36)     NOT NULL,
    description             TEXT            NOT NULL,
    meter_installation_id   UUID            REFERENCES meter_installations (id) ON DELETE RESTRICT,
    start_reading_id        UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    end_reading_id          UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
    tariff_id               UUID            REFERENCES utility_tariffs (id) ON DELETE RESTRICT,
    maintenance_cost_id     UUID            UNIQUE REFERENCES maintenance_costs (id) ON DELETE RESTRICT,
    quantity                NUMERIC(12, 2)  NOT NULL,
    unit_price_snapshot     NUMERIC(15, 2)  NOT NULL,
    tier_breakdown_json     JSONB,
    line_amount             NUMERIC(15, 0)  NOT NULL,
    draft_edit_reason       TEXT,
    CONSTRAINT uq_invoice_line_order UNIQUE (invoice_id, line_order),
    CONSTRAINT chk_inv_line_type CHECK (line_type IN (
        'RENT', 'ELECTRICITY', 'WATER', 'SERVICE_FEE', 'APPROVED_MAINTENANCE_CHARGE', 'MANUAL_DRAFT_ADJUSTMENT'
    ))
);

CREATE TABLE deposit_transactions (
    id                  UUID            PRIMARY KEY,
    contract_id         UUID            NOT NULL REFERENCES contracts (id) ON DELETE RESTRICT,
    tx_type             VARCHAR(36)     NOT NULL,
    signed_amount       NUMERIC(15, 0)  NOT NULL,
    related_invoice_id  UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    evidence_image_id   UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    description         TEXT            NOT NULL,
    actor_id            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_dep_tx_type CHECK (tx_type IN (
        'INITIAL_COLLECTION', 'ADDITIONAL_COLLECTION', 'RENEWAL_CARRYOVER_OUT',
        'RENEWAL_CARRYOVER_IN', 'DEDUCTION_UNPAID_INVOICE', 'DEDUCTION_DAMAGE',
        'DEDUCTION_EARLY_TERMINATION', 'REFUND_TO_TENANT', 'DEPOSIT_ADJUSTMENT'
    )),
    CONSTRAINT chk_dep_nonzero CHECK (signed_amount <> 0),
    CONSTRAINT chk_dep_damage_evidence CHECK (
        tx_type <> 'DEDUCTION_DAMAGE' OR evidence_image_id IS NOT NULL
    )
);

CREATE INDEX idx_deposit_tx_contract ON deposit_transactions (contract_id, created_at);

CREATE TABLE disputes (
    id                          UUID            PRIMARY KEY,
    landlord_id                 UUID            NOT NULL,
    tenant_account_id           UUID            NOT NULL,
    target_invoice_id           UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    target_meter_reading_id     UUID            REFERENCES meter_readings (id) ON DELETE RESTRICT,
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
    CONSTRAINT fk_disputes_ta_landlord FOREIGN KEY (tenant_account_id, landlord_id)
        REFERENCES tenant_accounts (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_dispute_target CHECK (num_nonnulls(target_invoice_id, target_meter_reading_id) >= 1),
    CONSTRAINT chk_dispute_tier CHECK (dispute_tier IN ('STANDARD', 'EXCEPTIONAL_LATE')),
    CONSTRAINT chk_dispute_status CHECK (status IN (
        'OPEN', 'LATE_REQUESTED', 'UNDER_REVIEW', 'ACCEPTED', 'REJECTED', 'RESOLVED'
    )),
    CONSTRAINT chk_dispute_late_just CHECK (
        dispute_tier <> 'EXCEPTIONAL_LATE' OR (late_justification IS NOT NULL AND LENGTH(BTRIM(late_justification)) > 0)
    ),
    CONSTRAINT chk_dispute_reject_reason CHECK (
        status <> 'REJECTED' OR (landlord_decision_reason IS NOT NULL AND LENGTH(BTRIM(landlord_decision_reason)) > 0)
    )
);

CREATE INDEX idx_disputes_blocking_reading
    ON disputes (target_meter_reading_id)
    WHERE status IN ('OPEN', 'LATE_REQUESTED', 'UNDER_REVIEW', 'ACCEPTED');

CREATE TABLE dispute_images (
    dispute_id      UUID    NOT NULL REFERENCES disputes (id) ON DELETE RESTRICT,
    image_id        UUID    NOT NULL REFERENCES image_metadata (id) ON DELETE RESTRICT,
    PRIMARY KEY (dispute_id, image_id)
);

CREATE TABLE invoice_adjustments (
    id                          UUID            PRIMARY KEY,
    original_invoice_id         UUID            NOT NULL REFERENCES invoices (id) ON DELETE RESTRICT,
    related_dispute_id          UUID            REFERENCES disputes (id) ON DELETE RESTRICT,
    adjustment_code             VARCHAR(32)     NOT NULL UNIQUE,
    adjustment_type             VARCHAR(20)     NOT NULL,
    status                      VARCHAR(20)     NOT NULL DEFAULT 'DRAFT',
    original_amount_snapshot    NUMERIC(15, 0)  NOT NULL,
    corrected_amount_snapshot   NUMERIC(15, 0)  NOT NULL,
    difference_amount           NUMERIC(15, 0)  NOT NULL,
    debit_cash_allocated        NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    debit_credit_applied        NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    debit_payment_status        VARCHAR(20)     NOT NULL DEFAULT 'NOT_APPLICABLE',
    debit_vietqr_reference      VARCHAR(32)     UNIQUE,
    evidence_image_id           UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    reason                      TEXT            NOT NULL,
    approved_by                 UUID            REFERENCES users (id) ON DELETE RESTRICT,
    approved_at                 TIMESTAMPTZ,
    created_at                  TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_adj_type CHECK (adjustment_type IN ('CREDIT_NOTE', 'DEBIT_NOTE')),
    CONSTRAINT chk_adj_status CHECK (status IN ('DRAFT', 'APPROVED', 'CANCELLED')),
    CONSTRAINT chk_adj_diff_pos CHECK (difference_amount > 0),
    CONSTRAINT chk_adj_debit_pay_status CHECK (debit_payment_status IN (
        'NOT_APPLICABLE', 'UNPAID', 'PARTIALLY_PAID', 'PAID'
    )),
    CONSTRAINT chk_adj_debit_settled_cap CHECK (
        debit_cash_allocated >= 0
        AND debit_credit_applied >= 0
        AND (adjustment_type <> 'DEBIT_NOTE' OR debit_cash_allocated + debit_credit_applied <= difference_amount)
    )
);

-- =============================================================================
-- 8. PAYMENT & CREDIT LEDGER MODULE
-- =============================================================================

CREATE TABLE landlord_bank_accounts (
    id                      UUID            PRIMARY KEY,
    landlord_id             UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    boarding_house_id       UUID,
    bank_bin                VARCHAR(12)     NOT NULL,
    bank_name               VARCHAR(64)     NOT NULL,
    account_number          VARCHAR(34)     NOT NULL,
    account_holder_name     VARCHAR(128)    NOT NULL,
    primary_provider        VARCHAR(20)     NOT NULL DEFAULT 'NONE_MANUAL',
    polling_cursor          VARCHAR(128),
    last_polled_at          TIMESTAMPTZ,
    is_active               BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_landlord_bank_acc UNIQUE (landlord_id, bank_bin, account_number),
    CONSTRAINT fk_lba_bh_landlord FOREIGN KEY (boarding_house_id, landlord_id)
        REFERENCES boarding_houses (id, landlord_id) ON DELETE RESTRICT,
    CONSTRAINT chk_lba_provider CHECK (primary_provider IN ('SEPAY', 'CASSO_V3', 'NONE_MANUAL'))
);

CREATE TABLE incoming_payment_events (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    provider                        VARCHAR(20)     NOT NULL,
    provider_event_id               VARCHAR(128)    NOT NULL,
    external_tx_id                  VARCHAR(128)    NOT NULL,
    destination_bank_account        VARCHAR(34)     NOT NULL,
    bank_transaction_reference      VARCHAR(128),
    raw_payload                     JSONB           NOT NULL,
    processing_outcome              VARCHAR(32)     NOT NULL,
    received_at                     TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_incoming_provider_event UNIQUE (provider, provider_event_id),
    CONSTRAINT chk_incoming_provider CHECK (provider IN ('SEPAY', 'CASSO_V3'))
);

CREATE TABLE payment_transactions (
    id                              UUID            PRIMARY KEY,
    landlord_id                     UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    bank_account_id                 UUID            REFERENCES landlord_bank_accounts (id) ON DELETE RESTRICT,
    incoming_event_id               UUID            REFERENCES incoming_payment_events (id) ON DELETE RESTRICT,
    payment_method                  VARCHAR(28)     NOT NULL,
    provider                        VARCHAR(32)     NOT NULL,
    destination_bank_account        VARCHAR(34)     NOT NULL,
    external_tx_id                  VARCHAR(128)    NOT NULL,
    bank_transaction_reference      VARCHAR(128),
    amount                          NUMERIC(15, 0)  NOT NULL,
    allocated_total                 NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    overpayment_credited_total      NUMERIC(15, 0)  NOT NULL DEFAULT 0,
    transfer_content                TEXT,
    status                          VARCHAR(24)     NOT NULL,
    occurred_at                     TIMESTAMPTZ     NOT NULL,
    verified_by                     UUID            REFERENCES users (id) ON DELETE RESTRICT,
    reversal_reason                 TEXT,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_payment_tx_provider_acct_ext UNIQUE (provider, destination_bank_account, external_tx_id),
    CONSTRAINT chk_ptx_method CHECK (payment_method IN (
        'VIETQR_AUTO', 'BANK_TRANSFER_MANUAL', 'CASH', 'DEPOSIT_OFFSET', 'DEMO_SIMULATED'
    )),
    CONSTRAINT chk_ptx_status CHECK (status IN (
        'UNMATCHED', 'MANUAL_REVIEW', 'VERIFIED', 'PARTIALLY_ALLOCATED', 'FULLY_ALLOCATED', 'REVERSED'
    )),
    CONSTRAINT chk_ptx_amounts CHECK (
        amount > 0
        AND allocated_total >= 0
        AND overpayment_credited_total >= 0
        AND allocated_total + overpayment_credited_total <= amount
    )
);

CREATE INDEX idx_payment_tx_cross_provider_ref
    ON payment_transactions (destination_bank_account, bank_transaction_reference)
    WHERE bank_transaction_reference IS NOT NULL;

CREATE TABLE tenant_payment_reports (
    id                      UUID            PRIMARY KEY,
    invoice_id              UUID            NOT NULL REFERENCES invoices (id) ON DELETE RESTRICT,
    submitted_by            UUID            NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    reported_amount         NUMERIC(15, 0)  NOT NULL,
    transfer_note           TEXT,
    proof_image_id          UUID            REFERENCES image_metadata (id) ON DELETE RESTRICT,
    status                  VARCHAR(20)     NOT NULL DEFAULT 'SUBMITTED',
    matched_payment_tx_id   UUID            REFERENCES payment_transactions (id) ON DELETE RESTRICT,
    reviewed_by             UUID            REFERENCES users (id) ON DELETE RESTRICT,
    review_note             TEXT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_tpr_amount CHECK (reported_amount > 0),
    CONSTRAINT chk_tpr_status CHECK (status IN ('SUBMITTED', 'MATCHED', 'REJECTED'))
);

CREATE TABLE payment_allocations (
    id                              UUID            PRIMARY KEY,
    payment_transaction_id          UUID            NOT NULL REFERENCES payment_transactions (id) ON DELETE RESTRICT,
    target_invoice_id               UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    target_debit_adjustment_id      UUID            REFERENCES invoice_adjustments (id) ON DELETE RESTRICT,
    allocated_amount                NUMERIC(15, 0)  NOT NULL,
    status                          VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE',
    allocated_by                    UUID            REFERENCES users (id) ON DELETE RESTRICT,
    created_at                      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    reversed_at                     TIMESTAMPTZ,
    CONSTRAINT chk_pa_single_target CHECK (num_nonnulls(target_invoice_id, target_debit_adjustment_id) = 1),
    CONSTRAINT chk_pa_amount CHECK (allocated_amount > 0),
    CONSTRAINT chk_pa_status CHECK (status IN ('ACTIVE', 'REVERSED'))
);

CREATE INDEX idx_payment_alloc_invoice ON payment_allocations (target_invoice_id) WHERE status = 'ACTIVE';

CREATE TABLE credit_ledger (
    id                      UUID            PRIMARY KEY,
    tenant_account_id       UUID            NOT NULL REFERENCES tenant_accounts (id) ON DELETE RESTRICT,
    entry_type              VARCHAR(36)     NOT NULL,
    signed_amount           NUMERIC(15, 0)  NOT NULL,
    related_invoice_id      UUID            REFERENCES invoices (id) ON DELETE RESTRICT,
    related_adjustment_id   UUID            REFERENCES invoice_adjustments (id) ON DELETE RESTRICT,
    related_payment_tx_id   UUID            REFERENCES payment_transactions (id) ON DELETE RESTRICT,
    reverses_entry_id       UUID            REFERENCES credit_ledger (id) ON DELETE RESTRICT,
    refund_reference        VARCHAR(128),
    reason                  TEXT            NOT NULL,
    actor_id                UUID            REFERENCES users (id) ON DELETE RESTRICT,
    created_at              TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_cl_type CHECK (entry_type IN (
        'PAYMENT_OVERPAYMENT_CREDIT', 'INVOICE_ADJUSTMENT_CREDIT',
        'CREDIT_APPLIED_TO_INVOICE', 'CREDIT_REFUND',
        'CREDIT_APPLICATION_REVERSAL', 'CREDIT_SOURCE_REVERSAL'
    )),
    CONSTRAINT chk_cl_sign_convention CHECK (
        (entry_type IN ('PAYMENT_OVERPAYMENT_CREDIT', 'INVOICE_ADJUSTMENT_CREDIT', 'CREDIT_APPLICATION_REVERSAL') AND signed_amount > 0)
        OR (entry_type IN ('CREDIT_APPLIED_TO_INVOICE', 'CREDIT_REFUND', 'CREDIT_SOURCE_REVERSAL') AND signed_amount < 0)
    )
);

CREATE INDEX idx_credit_ledger_ta ON credit_ledger (tenant_account_id, created_at);

-- =============================================================================
-- 9. NOTIFICATIONS & AUDIT LOG MODULES
-- =============================================================================

CREATE TABLE in_app_notifications (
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

CREATE INDEX idx_in_app_notif_unread
    ON in_app_notifications (recipient_user_id, priority, created_at DESC)
    WHERE read_at IS NULL;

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
    next_run_at         TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    last_error          TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_notif_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'DELIVERY_FAILED')),
    CONSTRAINT chk_notif_outbox_prio CHECK (priority IN ('EMERGENCY', 'URGENT', 'NORMAL', 'LOW'))
);

CREATE INDEX idx_notif_outbox_claimable
    ON notification_outbox (priority, next_run_at, lease_expires_at)
    WHERE status IN ('PENDING', 'PROCESSING');

CREATE TABLE audit_logs (
    id                  UUID            PRIMARY KEY,
    landlord_id         UUID            REFERENCES users (id) ON DELETE RESTRICT,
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
-- 10. IMMUTABILITY, APPEND-ONLY & STATE CONSISTENCY TRIGGERS
-- =============================================================================

-- 10.1 Generic Append-Only Ledger Protection (BR-30, BR-31, BR-37)
CREATE OR REPLACE FUNCTION fn_prevent_append_only_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Table % is append-only; % operation is strictly prohibited.', TG_TABLE_NAME, TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_audit_logs_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_credit_ledger_append_only
    BEFORE UPDATE OR DELETE ON credit_ledger
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_deposit_tx_append_only
    BEFORE UPDATE OR DELETE ON deposit_transactions
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_incoming_payment_events_append_only
    BEFORE UPDATE OR DELETE ON incoming_payment_events
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

CREATE TRIGGER trg_maint_status_events_append_only
    BEFORE UPDATE OR DELETE ON maintenance_status_events
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_append_only_mutation();

-- 10.2 Issued Invoice Immutability Protection (BR-24, BR-25)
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
        IF NEW.original_gross_total <> OLD.original_gross_total
           OR NEW.calculation_snapshot IS DISTINCT FROM OLD.calculation_snapshot
           OR NEW.contract_id <> OLD.contract_id
           OR NEW.room_id <> OLD.room_id
           OR NEW.billing_period <> OLD.billing_period THEN
            RAISE EXCEPTION 'Immutable financial fields of issued invoice % cannot be altered.', OLD.id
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

-- 10.3 Protect Invoice Lines Once Parent Invoice Leaves DRAFT (BR-25)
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
        RAISE EXCEPTION 'Cannot modify or delete lines of non-DRAFT invoice (status=%).', v_status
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

-- 10.4 Terminal Maintenance Request Immutability (MR-12)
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

-- 10.5 Room vs Active Contract Consistency Guard (BR-02)
CREATE OR REPLACE FUNCTION fn_prevent_available_room_with_active_contract()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.status <> 'OCCUPIED' AND EXISTS (
        SELECT 1 FROM contracts c WHERE c.room_id = NEW.id AND c.status = 'ACTIVE'
    ) THEN
        RAISE EXCEPTION 'Room % cannot be % while an ACTIVE contract exists (BR-02).', NEW.id, NEW.status
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_prevent_available_room_with_active_contract
    BEFORE UPDATE OF status ON rooms
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_available_room_with_active_contract();
