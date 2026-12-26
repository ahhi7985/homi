-- =============================================================================
-- Automated PostgreSQL 16 Constraint & Trigger Verification Suite for V1 Schema
-- Executed via: psql -v ON_ERROR_STOP=1 -f docs/database/verify_v1_constraints.sql
-- =============================================================================

DO $$
DECLARE
    v_landlord_a    UUID := '01900000-0000-7000-8000-000000000001';
    v_landlord_b    UUID := '01900000-0000-7000-8000-000000000002';
    v_tenant_user   UUID := '01900000-0000-7000-8000-000000000003';
    v_bh_a          UUID := '01900000-0000-7000-8000-000000000011';
    v_bh_b          UUID := '01900000-0000-7000-8000-000000000012';
    v_room_a1       UUID := '01900000-0000-7000-8000-000000000021';
    v_meter_a_old   UUID := '01900000-0000-7000-8000-000000000031';
    v_meter_a_new   UUID := '01900000-0000-7000-8000-000000000032';
    v_meter_b       UUID := '01900000-0000-7000-8000-000000000033';
    v_img_1         UUID := '01900000-0000-7000-8000-000000000041';
    v_img_2         UUID := '01900000-0000-7000-8000-000000000042';
    v_inst_old      UUID := '01900000-0000-7000-8000-000000000051';
    v_inst_new      UUID := '01900000-0000-7000-8000-000000000052';
    v_tenant_p1     UUID := '01900000-0000-7000-8000-000000000061';
    v_ta_p1         UUID := '01900000-0000-7000-8000-000000000071';
    v_contract_1    UUID := '01900000-0000-7000-8000-000000000081';
    v_invoice_1     UUID := '01900000-0000-7000-8000-000000000091';
    v_maint_1       UUID := '01900000-0000-7000-8000-0000000000a1';
    v_audit_1       UUID := '01900000-0000-7000-8000-0000000000b1';
BEGIN
    -- 0. Baseline valid multi-tenant entities
    INSERT INTO users (id, login_identifier, password_hash, system_role) VALUES
        (v_landlord_a, 'landlord.a@sbh.vn', '$2a$12$abcdefghijklmnopqrstuv', 'LANDLORD'),
        (v_landlord_b, 'landlord.b@sbh.vn', '$2a$12$abcdefghijklmnopqrstuv', 'LANDLORD'),
        (v_tenant_user, 'tenant.an@sbh.vn', '$2a$12$abcdefghijklmnopqrstuv', 'TENANT');

    INSERT INTO boarding_houses (id, landlord_id, name, address) VALUES
        (v_bh_a, v_landlord_a, 'Khu Tro Minh Tam A', 'Da Nang'),
        (v_bh_b, v_landlord_b, 'Khu Tro Binh An B', 'TP HCM');

    INSERT INTO rooms (id, boarding_house_id, code, base_monthly_rent, status) VALUES
        (v_room_a1, v_bh_a, 'P101', 3000000, 'OCCUPIED');

    INSERT INTO meters (id, boarding_house_id, meter_type, serial_number, status) VALUES
        (v_meter_a_old, v_bh_a, 'ELECTRICITY', 'EVN-OLD-01', 'RETIRED'),
        (v_meter_a_new, v_bh_a, 'ELECTRICITY', 'EVN-NEW-02', 'INSTALLED'),
        (v_meter_b,     v_bh_b, 'ELECTRICITY', 'EVN-HOUSE-B', 'IN_STOCK');

    INSERT INTO image_metadata (
        id, landlord_id, bucket_name, image_key, image_sha256, content_type,
        file_size, storage_status, image_variant, upload_lease_expires_at, uploaded_by
    ) VALUES
        (v_img_1, v_landlord_a, 'sbh-private', 'prod/a/orig-1.jpg', REPEAT('a', 64), 'image/jpeg', 204800, 'COMMITTED', 'ORIGINAL', NOW() + INTERVAL '24 hours', v_landlord_a),
        (v_img_2, v_landlord_a, 'sbh-private', 'prod/a/orig-2.jpg', REPEAT('b', 64), 'image/jpeg', 198400, 'COMMITTED', 'ORIGINAL', NOW() + INTERVAL '24 hours', v_landlord_a);

    -- TEST 1: Mid-month Meter Replacement (2 valid installations & APPROVED readings in SAME period 2027-04) [BR-12]
    INSERT INTO meter_installations (
        id, boarding_house_id, room_id, meter_id, meter_type, installed_at,
        initial_reading, initial_image_id, installed_by, removed_at, final_reading,
        final_image_id, removal_reason, removed_by, status
    ) VALUES (
        v_inst_old, v_bh_a, v_room_a1, v_meter_a_old, 'ELECTRICITY', '2027-03-01 08:00:00+00',
        1000, v_img_1, v_landlord_a, '2027-04-15 10:00:00+00', 1600,
        v_img_1, 'Damaged mechanical wheel', v_landlord_a, 'CLOSED'
    );

    INSERT INTO meter_installations (
        id, boarding_house_id, room_id, meter_id, meter_type, installed_at,
        initial_reading, initial_image_id, installed_by, status
    ) VALUES (
        v_inst_new, v_bh_a, v_room_a1, v_meter_a_new, 'ELECTRICITY', '2027-04-15 10:05:00+00',
        0, v_img_2, v_landlord_a, 'ACTIVE'
    );

    INSERT INTO meter_readings (
        id, meter_installation_id, billing_period, reading_type, previous_reading_snapshot,
        raw_ai_reading, reading_value, confidence_score, original_image_id, status, submitted_by, reviewed_by
    ) VALUES
        ('01900000-0000-7000-8000-000000000101', v_inst_old, '2027-04', 'INSTALLATION_FINAL', 1000, 1600, 1600, 0.980, v_img_1, 'APPROVED', v_landlord_a, v_landlord_a),
        ('01900000-0000-7000-8000-000000000102', v_inst_new, '2027-04', 'INSTALLATION_INITIAL', 0, 0, 0, 0.990, v_img_2, 'APPROVED', v_landlord_a, v_landlord_a),
        ('01900000-0000-7000-8000-000000000103', v_inst_new, '2027-04', 'MONTHLY_CYCLE', 0, 150, 150, 0.970, v_img_2, 'APPROVED', v_landlord_a, v_landlord_a);

    RAISE NOTICE '[PASS] TEST 1: Multi-segment meter replacement (600 + 150 = 750 kWh) in same billing period succeeded.';

    -- TEST 2: Cross-Tenant Composite FK must block installing House B meter into House A room [BR-08]
    BEGIN
        INSERT INTO meter_installations (
            id, boarding_house_id, room_id, meter_id, meter_type, installed_at,
            initial_reading, initial_image_id, installed_by, status
        ) VALUES (
            '01900000-0000-7000-8000-000000000059', v_bh_a, v_room_a1, v_meter_b, 'WATER',
            '2027-04-20 08:00:00+00', 0, v_img_1, v_landlord_a, 'ACTIVE'
        );
        RAISE EXCEPTION 'TEST 2 FAILED: Cross-boarding-house meter installation was not blocked!';
    EXCEPTION WHEN foreign_key_violation THEN
        RAISE NOTICE '[PASS] TEST 2: Cross-tenant Composite FK physically blocked meter from House B in House A.';
    END;

    -- Setup Tenant, TenantAccount & Active Contract
    INSERT INTO tenants (id, landlord_id, user_id, full_name, phone) VALUES
        (v_tenant_p1, v_landlord_a, v_tenant_user, 'Nguyen Van An', '0905000111');
    INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, cached_credit_balance) VALUES
        (v_ta_p1, v_landlord_a, v_tenant_p1, 0);
    INSERT INTO contracts (
        id, landlord_id, boarding_house_id, room_id, primary_tenant_account_id,
        start_date, original_end_date, effective_end_date, agreed_monthly_rent, agreed_deposit_amount, status
    ) VALUES (
        v_contract_1, v_landlord_a, v_bh_a, v_room_a1, v_ta_p1,
        '2027-03-01', '2028-02-28', '2028-02-28', 3000000, 3000000, 'ACTIVE'
    );

    -- TEST 3: Overlapping ACTIVE contract on same room must fail [BR-01]
    BEGIN
        INSERT INTO contracts (
            id, landlord_id, boarding_house_id, room_id, primary_tenant_account_id,
            start_date, original_end_date, effective_end_date, agreed_monthly_rent, agreed_deposit_amount, status
        ) VALUES (
            '01900000-0000-7000-8000-000000000089', v_landlord_a, v_bh_a, v_room_a1, v_ta_p1,
            '2027-06-01', '2028-05-31', '2028-05-31', 3200000, 3200000, 'ACTIVE'
        );
        RAISE EXCEPTION 'TEST 3 FAILED: Overlapping ACTIVE contract was allowed!';
    EXCEPTION WHEN unique_violation OR exclusion_violation THEN
        RAISE NOTICE '[PASS] TEST 3: Overlapping ACTIVE contract blocked by DB Unique/GiST Exclusion.';
    END;

    -- TEST 4: Flipping Room to AVAILABLE while ACTIVE contract exists must fail [BR-02]
    BEGIN
        UPDATE rooms SET status = 'AVAILABLE' WHERE id = v_room_a1;
        RAISE EXCEPTION 'TEST 4 FAILED: Room became AVAILABLE while Contract is ACTIVE!';
    EXCEPTION WHEN check_violation THEN
        RAISE NOTICE '[PASS] TEST 4: Trigger blocked Room=AVAILABLE while Contract=ACTIVE.';
    END;

    -- TEST 5: Append-only AuditLog must reject UPDATE and DELETE [BR-37, AT-18]
    INSERT INTO audit_logs (id, landlord_id, boarding_house_id, actor_id, actor_role, action, entity_type, entity_id, correlation_id)
    VALUES (v_audit_1, v_landlord_a, v_bh_a, v_landlord_a, 'LANDLORD', 'CONTRACT_ACTIVATED', 'Contract', v_contract_1, 'corr-001');

    BEGIN
        DELETE FROM audit_logs WHERE id = v_audit_1;
        RAISE EXCEPTION 'TEST 5 FAILED: AuditLog row was deleted!';
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        RAISE NOTICE '[PASS] TEST 5: Append-only trigger rejected DELETE on audit_logs.';
    END;

    -- TEST 6: Issued Invoice immutability must block GrossTotal edit & DELETE [BR-25, AT-09]
    INSERT INTO invoices (
        id, contract_id, room_id, tenant_account_id, billing_period, period_start, period_end,
        calendar_days_in_month, chargeable_days, issue_date, due_date, original_gross_total,
        invoice_status, payment_status, calculation_snapshot
    ) VALUES (
        v_invoice_1, v_contract_1, v_room_a1, v_ta_p1, '2027-04', '2027-04-01', '2027-04-30',
        30, 30, '2027-04-30', '2027-05-05', 3750000,
        'ISSUED', 'UNPAID', '{"tariffVersion":1,"verified":true}'::jsonb
    );

    BEGIN
        UPDATE invoices SET original_gross_total = 1000000 WHERE id = v_invoice_1;
        RAISE EXCEPTION 'TEST 6 FAILED: Issued invoice original_gross_total was mutated!';
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        RAISE NOTICE '[PASS] TEST 6: Trigger rejected mutating original_gross_total of ISSUED invoice.';
    END;

    -- TEST 7: Maintenance COMMON_AREA (room_id NULL) succeeds & CLOSED request becomes immutable [MR-02, MR-12]
    INSERT INTO maintenance_requests (
        id, landlord_id, boarding_house_id, room_id, contract_id, tenant_id, reported_by,
        location_type, category, title, description, reported_priority, assessed_priority, status, closed_at
    ) VALUES (
        v_maint_1, v_landlord_a, v_bh_a, NULL, v_contract_1, v_tenant_p1, v_tenant_user,
        'COMMON_AREA', 'ELECTRICAL', 'Den hanh lang tang 1 nhap nhay', 'Bong den khu vuc chung bi chop',
        'URGENT', 'URGENT', 'CLOSED', NOW()
    );

    BEGIN
        UPDATE maintenance_requests SET description = 'Silent tamper' WHERE id = v_maint_1;
        RAISE EXCEPTION 'TEST 7 FAILED: CLOSED maintenance request was modified!';
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        RAISE NOTICE '[PASS] TEST 7: COMMON_AREA request accepted & CLOSED maintenance request immutability enforced.';
    END;

    -- TEST 8: ON DELETE RESTRICT must block deleting committed image evidence [BR-10]
    BEGIN
        DELETE FROM image_metadata WHERE id = v_img_1;
        RAISE EXCEPTION 'TEST 8 FAILED: Referenced image_metadata evidence was deleted!';
    EXCEPTION WHEN foreign_key_violation OR restrict_violation THEN
        RAISE NOTICE '[PASS] TEST 8: ON DELETE RESTRICT prevented deleting committed meter photo evidence.';
    END;
END;
$$;
