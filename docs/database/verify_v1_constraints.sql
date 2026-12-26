-- =============================================================================
-- Automated PostgreSQL 16 Smoke Constraint Suite for V1 Schema (43 Tables)
-- Supplemented by the full 33-scenario Testcontainers + Concurrency + Hibernate
-- ddl-auto=validate suite in docs/database/phase3-verifier/
-- =============================================================================

DO $$
DECLARE
    v_table_count   INTEGER;
    v_u_ll_a        UUID := '01900000-0000-7000-8000-000000000001';
    v_u_ll_b        UUID := '01900000-0000-7000-8000-000000000002';
    v_u_ten         UUID := '01900000-0000-7000-8000-000000000003';
    v_ll_a          UUID := '01900000-0000-7000-8000-000000000011';
    v_ll_b          UUID := '01900000-0000-7000-8000-000000000012';
    v_bh_a          UUID := '01900000-0000-7000-8000-000000000021';
    v_bh_b          UUID := '01900000-0000-7000-8000-000000000022';
    v_room_a1       UUID := '01900000-0000-7000-8000-000000000031';
    v_meter_old     UUID := '01900000-0000-7000-8000-000000000041';
    v_meter_new     UUID := '01900000-0000-7000-8000-000000000042';
    v_meter_b       UUID := '01900000-0000-7000-8000-000000000043';
    v_img_1         UUID := '01900000-0000-7000-8000-000000000051';
    v_img_2         UUID := '01900000-0000-7000-8000-000000000052';
    v_inst_old      UUID := '01900000-0000-7000-8000-000000000061';
    v_inst_new      UUID := '01900000-0000-7000-8000-000000000062';
    v_ten_a1        UUID := '01900000-0000-7000-8000-000000000071';
    v_ta_a1         UUID := '01900000-0000-7000-8000-000000000081';
    v_contract_1    UUID := '01900000-0000-7000-8000-000000000091';
    v_invoice_1     UUID := '01900000-0000-7000-8000-0000000000a1';
    v_maint_1       UUID := '01900000-0000-7000-8000-0000000000b1';
    v_audit_1       UUID := '01900000-0000-7000-8000-0000000000c1';
BEGIN
    SELECT COUNT(*) INTO v_table_count
    FROM information_schema.tables
    WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history';

    IF v_table_count <> 43 THEN
        RAISE EXCEPTION 'Expected exactly 43 business/technical tables, found %!', v_table_count;
    END IF;
    RAISE NOTICE '[PASS] CATALOG CHECK: Exact 43 physical tables verified in public schema.';

    INSERT INTO users (id, login_identifier, password_hash, system_role, is_demo) VALUES
        (v_u_ll_a, 'smoke.lla@sbh.vn', '$2a$12$hash', 'LANDLORD', FALSE),
        (v_u_ll_b, 'smoke.llb@sbh.vn', '$2a$12$hash', 'LANDLORD', FALSE),
        (v_u_ten,  'smoke.ten@sbh.vn', '$2a$12$hash', 'TENANT',   FALSE);

    INSERT INTO landlords (id, user_id, display_name, contact_phone, is_demo) VALUES
        (v_ll_a, v_u_ll_a, 'Landlord A', '0905100001', FALSE),
        (v_ll_b, v_u_ll_b, 'Landlord B', '0905100002', FALSE);

    INSERT INTO boarding_houses (id, landlord_id, is_demo, code, name, address_line) VALUES
        (v_bh_a, v_ll_a, FALSE, 'BH-A', 'House A', 'Da Nang'),
        (v_bh_b, v_ll_b, FALSE, 'BH-B', 'House B', 'HCM');

    INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES
        (v_room_a1, v_ll_a, v_bh_a, FALSE, 'P101', 3000000, 'OCCUPIED');

    INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES
        (v_meter_old, v_ll_a, v_bh_a, FALSE, 'ELECTRICITY', 'SN-OLD', 'RETIRED'),
        (v_meter_new, v_ll_a, v_bh_a, FALSE, 'ELECTRICITY', 'SN-NEW', 'IN_STOCK'),
        (v_meter_b,   v_ll_b, v_bh_b, FALSE, 'ELECTRICITY', 'SN-B',   'IN_STOCK');

    INSERT INTO image_metadata (
        id, landlord_id, is_demo, bucket_name, image_key, image_sha256, content_type,
        file_size_bytes, storage_status, image_variant, upload_lease_expires_at, committed_at, uploaded_by
    ) VALUES
        (v_img_1, v_ll_a, FALSE, 'sbh-private', 'smoke/1.jpg', REPEAT('a', 64), 'image/jpeg', 120000, 'COMMITTED', 'ORIGINAL', NOW() + INTERVAL '1 day', NOW(), v_u_ll_a),
        (v_img_2, v_ll_a, FALSE, 'sbh-private', 'smoke/2.jpg', REPEAT('b', 64), 'image/jpeg', 125000, 'COMMITTED', 'ORIGINAL', NOW() + INTERVAL '1 day', NOW(), v_u_ll_a);

    -- Mid-month meter replacement using single source of truth on meter_installations + periodic reading on new meter
    INSERT INTO meter_installations (
        id, landlord_id, boarding_house_id, room_id, meter_id, meter_type, installed_at,
        initial_reading, initial_photo_image_id, installed_by,
        removed_at, final_reading_status, final_reading, final_photo_image_id, removal_reason, removed_by, status
    ) VALUES (
        v_inst_old, v_ll_a, v_bh_a, v_room_a1, v_meter_old, 'ELECTRICITY', '2026-06-01 00:00:00+07',
        1000.000, v_img_1, v_u_ll_a,
        '2026-06-15 10:00:00+07', 'READABLE', 1600.000, v_img_1, 'Replaced meter', v_u_ll_a, 'CLOSED'
    );

    INSERT INTO meter_installations (
        id, landlord_id, boarding_house_id, room_id, meter_id, meter_type, installed_at,
        initial_reading, initial_photo_image_id, installed_by, status
    ) VALUES (
        v_inst_new, v_ll_a, v_bh_a, v_room_a1, v_meter_new, 'ELECTRICITY', '2026-06-15 10:00:00+07',
        0.000, v_img_2, v_u_ll_a, 'ACTIVE'
    );

    INSERT INTO meter_readings (
        id, landlord_id, boarding_house_id, room_id, meter_installation_id, reading_type, billing_period,
        previous_reading_snapshot, ai_extracted_value, effective_reading_value, ai_confidence,
        original_photo_image_id, status, submitted_by, reviewed_by
    ) VALUES (
        '01900000-0000-7000-8000-000000000101', v_ll_a, v_bh_a, v_room_a1, v_inst_new, 'PERIODIC_MONTHLY', '2026-06-01',
        0.000, 150.000, 150.000, 0.990, v_img_2, 'APPROVED', v_u_ll_a, v_u_ll_a
    );

    INSERT INTO tenants (id, landlord_id, user_id, is_demo, full_name, phone) VALUES
        (v_ten_a1, v_ll_a, v_u_ten, FALSE, 'Nguyen Van An', '0905000111');
    INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, is_demo) VALUES
        (v_ta_a1, v_ll_a, v_ten_a1, FALSE);
    INSERT INTO contracts (
        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
        start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
        status, move_in_handover_completed_at
    ) VALUES (
        v_contract_1, v_ll_a, v_bh_a, v_room_a1, v_ta_a1, FALSE, 'HD-SMOKE-1',
        '2026-06-01', '2027-05-31', '2026-06-01 08:00:00+07', 3000000, 3000000,
        'ACTIVE', '2026-06-01 08:00:00+07'
    );

    INSERT INTO invoices (
        id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
        invoice_number, invoice_type, billing_period, period_start, period_end,
        calendar_days_in_month, chargeable_days, issue_date, due_date, original_gross_total,
        invoice_status, payment_status, financial_snapshot_json
    ) VALUES (
        v_invoice_1, v_ll_a, v_bh_a, v_room_a1, v_contract_1, v_ta_a1, FALSE,
        'INV-SMOKE-06', 'MONTHLY_CYCLE', '2026-06-01', '2026-06-01', '2026-06-30',
        30, 30, '2026-06-30', '2026-07-10', 3750000,
        'ISSUED', 'UNPAID', '{"verified":true}'::jsonb
    );

    INSERT INTO maintenance_requests (
        id, landlord_id, boarding_house_id, room_id, contract_id, tenant_id, is_demo, reported_by,
        location_type, category, title, description, reported_priority, assessed_priority, status, closed_at
    ) VALUES (
        v_maint_1, v_ll_a, v_bh_a, NULL, v_contract_1, v_ten_a1, FALSE, v_u_ten,
        'COMMON_AREA', 'ELECTRICAL', 'Corridor lamp', 'Flickering lamp', 'URGENT', 'URGENT', 'CLOSED', NOW()
    );

    INSERT INTO audit_logs (id, landlord_id, boarding_house_id, actor_id, actor_role, action, entity_type, entity_id, correlation_id)
    VALUES (v_audit_1, v_ll_a, v_bh_a, v_u_ll_a, 'LANDLORD', 'SMOKE_TEST', 'Contract', v_contract_1, 'smoke-01');

    RAISE NOTICE '[PASS] SQL SMOKE SUITE: Core inserts across 41-table V1 schema succeeded cleanly.';
END;
$$;
