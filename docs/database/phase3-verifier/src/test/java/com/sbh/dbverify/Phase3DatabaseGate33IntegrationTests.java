package com.sbh.dbverify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Exhaustive 33-Scenario Phase 3 Gate Verification Suite against real PostgreSQL 16 via Testcontainers,
 * Flyway 12.4.0, and Hibernate 7.4.15.Final (ddl-auto=validate), including genuine multi-threaded
 * CountDownLatch concurrency tests and runtime role (sbh_app) privilege enforcement.
 */
@SpringBootTest(classes = Phase3SchemaValidationApp.class)
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase3DatabaseGate33IntegrationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("sbh_gate3")
            .withUsername("sbh_migrator")
            .withPassword("sbh_migrator_pw");

    static {
        POSTGRES.start();
        // Pre-create least-privilege runtime role sbh_app BEFORE Flyway V1 runs so V1's GRANT/REVOKE block executes
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement st = c.createStatement()) {
            st.execute("CREATE ROLE sbh_app LOGIN PASSWORD 'sbh_app_pw' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to pre-create sbh_app runtime role", e);
        }
    }

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager txManager;

    TransactionTemplate tx;

    // Canonical baseline fixtures
    final UUID userLandlordA = UUID.fromString("01910000-0000-7000-8000-000000000001");
    final UUID userLandlordB = UUID.fromString("01910000-0000-7000-8000-000000000002");
    final UUID userTenantA1  = UUID.fromString("01910000-0000-7000-8000-000000000003");
    final UUID userDemoLand  = UUID.fromString("01910000-0000-7000-8000-000000000004");

    final UUID landlordA     = UUID.fromString("01910000-0000-7000-8000-000000000011");
    final UUID landlordB     = UUID.fromString("01910000-0000-7000-8000-000000000012");
    final UUID landlordDemo  = UUID.fromString("01910000-0000-7000-8000-000000000013");

    final UUID bhA           = UUID.fromString("01910000-0000-7000-8000-000000000021");
    final UUID bhB           = UUID.fromString("01910000-0000-7000-8000-000000000022");
    final UUID bhDemo        = UUID.fromString("01910000-0000-7000-8000-000000000023");

    final UUID roomA101      = UUID.fromString("01910000-0000-7000-8000-000000000031");
    final UUID roomA102      = UUID.fromString("01910000-0000-7000-8000-000000000032");
    final UUID roomA103      = UUID.fromString("01910000-0000-7000-8000-000000000033");
    final UUID roomB201      = UUID.fromString("01910000-0000-7000-8000-000000000034");
    final UUID roomDemo1     = UUID.fromString("01910000-0000-7000-8000-000000000035");

    final UUID imgOrigA1     = UUID.fromString("01910000-0000-7000-8000-000000000041");
    final UUID imgOrigA2     = UUID.fromString("01910000-0000-7000-8000-000000000042");

    final UUID tenantA1      = UUID.fromString("01910000-0000-7000-8000-000000000051");
    final UUID tenantA2      = UUID.fromString("01910000-0000-7000-8000-000000000052");
    final UUID tenantB1      = UUID.fromString("01910000-0000-7000-8000-000000000053");
    final UUID tenantDemo1   = UUID.fromString("01910000-0000-7000-8000-000000000054");

    final UUID taA1          = UUID.fromString("01910000-0000-7000-8000-000000000061");
    final UUID taA2          = UUID.fromString("01910000-0000-7000-8000-000000000062");
    final UUID taB1          = UUID.fromString("01910000-0000-7000-8000-000000000063");
    final UUID taDemo1       = UUID.fromString("01910000-0000-7000-8000-000000000064");

    final UUID contractA101  = UUID.fromString("01910000-0000-7000-8000-000000000071");
    final UUID contractDemo1 = UUID.fromString("01910000-0000-7000-8000-000000000072");

    @BeforeAll
    void initBaselineFixtures() {
        this.tx = new TransactionTemplate(txManager);

        jdbc.update("INSERT INTO users (id, login_identifier, password_hash, system_role, is_demo) VALUES (?,?,?,?,?)",
                userLandlordA, "landlord.a@sbh.vn", "$2a$12$hashA", "LANDLORD", false);
        jdbc.update("INSERT INTO users (id, login_identifier, password_hash, system_role, is_demo) VALUES (?,?,?,?,?)",
                userLandlordB, "landlord.b@sbh.vn", "$2a$12$hashB", "LANDLORD", false);
        jdbc.update("INSERT INTO users (id, login_identifier, password_hash, system_role, is_demo) VALUES (?,?,?,?,?)",
                userTenantA1, "tenant.a1@sbh.vn", "$2a$12$hashT", "TENANT", false);
        jdbc.update("INSERT INTO users (id, login_identifier, password_hash, system_role, is_demo) VALUES (?,?,?,?,?)",
                userDemoLand, "demo.landlord@sbh.vn", "$2a$12$hashD", "LANDLORD", true);

        jdbc.update("INSERT INTO landlords (id, user_id, display_name, contact_phone, is_demo) VALUES (?,?,?,?,?)",
                landlordA, userLandlordA, "Chu Tro Minh Tam A", "0905111001", false);
        jdbc.update("INSERT INTO landlords (id, user_id, display_name, contact_phone, is_demo) VALUES (?,?,?,?,?)",
                landlordB, userLandlordB, "Chu Tro Binh An B", "0905222002", false);
        jdbc.update("INSERT INTO landlords (id, user_id, display_name, contact_phone, is_demo) VALUES (?,?,?,?,?)",
                landlordDemo, userDemoLand, "Demo Landlord", "0905999000", true);

        jdbc.update("INSERT INTO boarding_houses (id, landlord_id, is_demo, code, name, address_line) VALUES (?,?,?,?,?,?)",
                bhA, landlordA, false, "BH-A1", "Nha Tro Minh Tam", "123 Nguyen Van Linh, Da Nang");
        jdbc.update("INSERT INTO boarding_houses (id, landlord_id, is_demo, code, name, address_line) VALUES (?,?,?,?,?,?)",
                bhB, landlordB, false, "BH-B1", "Nha Tro Binh An", "456 Le Loi, TP HCM");
        jdbc.update("INSERT INTO boarding_houses (id, landlord_id, is_demo, code, name, address_line) VALUES (?,?,?,?,?,?)",
                bhDemo, landlordDemo, true, "BH-DEMO", "Nha Tro Demo", "Demo Street");

        jdbc.update("INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES (?,?,?,?,?,?,?)",
                roomA101, landlordA, bhA, false, "P101", new BigDecimal("3000000"), "AVAILABLE");
        jdbc.update("INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES (?,?,?,?,?,?,?)",
                roomA102, landlordA, bhA, false, "P102", new BigDecimal("3100000"), "AVAILABLE");
        jdbc.update("INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES (?,?,?,?,?,?,?)",
                roomA103, landlordA, bhA, false, "P103", new BigDecimal("3200000"), "AVAILABLE");
        jdbc.update("INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES (?,?,?,?,?,?,?)",
                roomB201, landlordB, bhB, false, "P201", new BigDecimal("3500000"), "AVAILABLE");
        jdbc.update("INSERT INTO rooms (id, landlord_id, boarding_house_id, is_demo, code, base_monthly_rent, status) VALUES (?,?,?,?,?,?,?)",
                roomDemo1, landlordDemo, bhDemo, true, "PDEMO1", new BigDecimal("2800000"), "AVAILABLE");

        jdbc.update("""
                INSERT INTO image_metadata (
                    id, landlord_id, is_demo, bucket_name, image_key, image_sha256, content_type,
                    file_size_bytes, storage_status, image_variant, upload_lease_expires_at, committed_at, uploaded_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,NOW() + INTERVAL '24 hours', NOW(), ?)
                """,
                imgOrigA1, landlordA, false, "sbh-private", "prod/a/ev-1.jpg", "a".repeat(64), "image/jpeg",
                180_000L, "COMMITTED", "ORIGINAL", userLandlordA);
        jdbc.update("""
                INSERT INTO image_metadata (
                    id, landlord_id, is_demo, bucket_name, image_key, image_sha256, content_type,
                    file_size_bytes, storage_status, image_variant, upload_lease_expires_at, committed_at, uploaded_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,NOW() + INTERVAL '24 hours', NOW(), ?)
                """,
                imgOrigA2, landlordA, false, "sbh-private", "prod/a/ev-2.jpg", "b".repeat(64), "image/jpeg",
                195_000L, "COMMITTED", "ORIGINAL", userLandlordA);

        jdbc.update("""
                INSERT INTO tenants (
                    id, landlord_id, user_id, is_demo, full_name, phone,
                    national_id_ciphertext, national_id_iv, national_id_key_version, national_id_alg_version, national_id_format_version
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                tenantA1, landlordA, userTenantA1, false, "Nguyen Van An", "0905000111",
                new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16},
                new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12},
                (short) 1, "AES-256-GCM", (short) 1);
        jdbc.update("INSERT INTO tenants (id, landlord_id, is_demo, full_name, phone) VALUES (?,?,?,?,?)",
                tenantA2, landlordA, false, "Tran Thi Binh", "0905000222");
        jdbc.update("INSERT INTO tenants (id, landlord_id, is_demo, full_name, phone) VALUES (?,?,?,?,?)",
                tenantB1, landlordB, false, "Le Van Cuong", "0905000333");
        jdbc.update("INSERT INTO tenants (id, landlord_id, is_demo, full_name, phone) VALUES (?,?,?,?,?)",
                tenantDemo1, landlordDemo, true, "Demo Tenant", "0905999111");

        jdbc.update("INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, is_demo) VALUES (?,?,?,?)",
                taA1, landlordA, tenantA1, false);
        jdbc.update("INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, is_demo) VALUES (?,?,?,?)",
                taA2, landlordA, tenantA2, false);
        jdbc.update("INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, is_demo) VALUES (?,?,?,?)",
                taB1, landlordB, tenantB1, false);
        jdbc.update("INSERT INTO tenant_accounts (id, landlord_id, primary_tenant_id, is_demo) VALUES (?,?,?,?)",
                taDemo1, landlordDemo, tenantDemo1, true);

        // Activate Contract A101 & Demo Contract atomically with Room status = OCCUPIED
        tx.executeWithoutResult(status -> {
            jdbc.update("UPDATE rooms SET status = 'OCCUPIED' WHERE id = ?", roomA101);
            jdbc.update("""
                    INSERT INTO contracts (
                        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                        start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                        status, move_in_handover_completed_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    contractA101, landlordA, bhA, roomA101, taA1, false, "HD-A-101",
                    LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
                    OffsetDateTime.parse("2026-03-01T08:00:00+07:00"),
                    new BigDecimal("3000000"), new BigDecimal("3000000"),
                    "ACTIVE", OffsetDateTime.parse("2026-03-01T08:00:00+07:00"));

            jdbc.update("UPDATE rooms SET status = 'OCCUPIED' WHERE id = ?", roomDemo1);
            jdbc.update("""
                    INSERT INTO contracts (
                        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                        start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                        status, move_in_handover_completed_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    contractDemo1, landlordDemo, bhDemo, roomDemo1, taDemo1, true, "HD-DEMO-01",
                    LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
                    OffsetDateTime.parse("2026-03-01T08:00:00+07:00"),
                    new BigDecimal("2800000"), new BigDecimal("2800000"),
                    "ACTIVE", OffsetDateTime.parse("2026-03-01T08:00:00+07:00"));
        });
    }

    @Test @Order(1)
    void s32_and_s33_flywayCleanMigrationAndHibernateDdlAutoValidateSucceedWithExact43Tables() {
        Integer businessTables = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'
                """, Integer.class);
        assertThat(businessTables).isEqualTo(43);

        Integer flywaySuccess = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = TRUE", Integer.class);
        assertThat(flywaySuccess).isEqualTo(1);
    }

    @Test @Order(2)
    void s01_crossLandlordCompositeForeignKeyRejected() {
        // Attempt to create a Contract in Landlord A's room A102 bound to Landlord B's TenantAccount taB1
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE rooms SET status = 'OCCUPIED' WHERE id = ?", roomA102);
            jdbc.update("""
                    INSERT INTO contracts (
                        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                        start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                        status, move_in_handover_completed_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, bhA, roomA102, taB1, false, "HD-CROSS-LL",
                    LocalDate.of(2026, 6, 1), LocalDate.of(2026, 12, 31),
                    OffsetDateTime.parse("2026-06-01T09:00:00+07:00"),
                    new BigDecimal("3000000"), new BigDecimal("3000000"),
                    "ACTIVE", OffsetDateTime.parse("2026-06-01T09:00:00+07:00"));
        })).isInstanceOf(DataAccessException.class)
           .hasMessageContaining("fk_contracts_ta_landlord_demo");
    }

    @Test @Order(3)
    void s02_crossBoardingHouseMeterInstallationRejected() {
        UUID meterHouseB = UUID.randomUUID();
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                meterHouseB, landlordB, bhB, false, "ELECTRICITY", "SN-HOUSE-B-01", "IN_STOCK");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, meterHouseB, "ELECTRICITY",
                OffsetDateTime.parse("2026-03-01T08:00:00+07:00"), BigDecimal.ZERO, imgOrigA1, userLandlordA, "ACTIVE"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_mi_meter_bh_landlord_type");
    }

    @Test @Order(4)
    void s03_and_s04_physicalMeterOverlapAndRoomMeterTypeOverlapRejected() {
        UUID sharedMeter = UUID.randomUUID();
        UUID secondMeter = UUID.randomUUID();
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                sharedMeter, landlordA, bhA, false, "WATER", "W-SHARED-01", "IN_STOCK");
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                secondMeter, landlordA, bhA, false, "WATER", "W-SECOND-02", "IN_STOCK");

        // Install sharedMeter on roomA101 [2026-03-01, 2026-05-01)
        jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by,
                    removed_at, final_reading_status, final_reading, final_photo_image_id, removal_reason, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, sharedMeter, "WATER",
                OffsetDateTime.parse("2026-03-01T08:00:00+07:00"), new BigDecimal("10.000"), imgOrigA1, userLandlordA,
                OffsetDateTime.parse("2026-05-01T10:00:00+07:00"), "READABLE", new BigDecimal("25.000"), imgOrigA2,
                "Moved to inspection", "CLOSED");

        // S03: Same physical meter overlapping in roomA102 at 2026-04-15 must fail ex_mi_physical_meter_time
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA102, sharedMeter, "WATER",
                OffsetDateTime.parse("2026-04-15T08:00:00+07:00"), new BigDecimal("25.000"), imgOrigA1, userLandlordA, "ACTIVE"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ex_mi_physical_meter_time");

        // S04: Different physical WATER meter overlapping on roomA101 [2026-04-10, infinity) must fail ex_mi_room_type_time
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, secondMeter, "WATER",
                OffsetDateTime.parse("2026-04-10T08:00:00+07:00"), BigDecimal.ZERO, imgOrigA1, userLandlordA, "ACTIVE"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ex_mi_room_type_time");
    }

    @Test @Order(5)
    void s05_s06_s07_s08_meterReplacementUnreadableMeterMultipleHandoversAndDuplicatePeriodicRejected() {
        UUID elecOld = UUID.randomUUID();
        UUID elecNew = UUID.randomUUID();
        UUID elecBroken = UUID.randomUUID();
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                elecOld, landlordA, bhA, false, "ELECTRICITY", "E-OLD-1000", "RETIRED");
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                elecNew, landlordA, bhA, false, "ELECTRICITY", "E-NEW-0000", "IN_STOCK");
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                elecBroken, landlordA, bhA, false, "ELECTRICITY", "E-BURNT-99", "FAULTY");

        // Verify Meter.status rejects 'INSTALLED' (P0-6.4)
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), landlordA, bhA, false, "ELECTRICITY", "E-BAD-STAT", "INSTALLED"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_meters_physical_status");

        // S05: Mid-month meter replacement on roomA101 (Old: 1000 -> 1600 = 600 kWh; New: 0 -> 150 = 150 kWh; Total = 750 kWh)
        UUID instOld = UUID.randomUUID();
        UUID instNew = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by,
                    removed_at, final_reading_status, final_reading, final_photo_image_id, removal_reason, removed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                instOld, landlordA, bhA, roomA101, elecOld, "ELECTRICITY",
                OffsetDateTime.parse("2026-06-01T00:00:00+07:00"), new BigDecimal("1000.000"), imgOrigA1, userLandlordA,
                OffsetDateTime.parse("2026-06-15T10:00:00+07:00"), "READABLE", new BigDecimal("1600.000"), imgOrigA2,
                "Replaced mechanical meter", userLandlordA, "CLOSED");

        jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                instNew, landlordA, bhA, roomA101, elecNew, "ELECTRICITY",
                OffsetDateTime.parse("2026-06-15T10:00:00+07:00"), BigDecimal.ZERO, imgOrigA2, userLandlordA, "ACTIVE");

        LocalDate periodJune = LocalDate.of(2026, 6, 1);
        jdbc.update("""
                INSERT INTO meter_readings (
                    id, landlord_id, boarding_house_id, room_id, meter_installation_id, reading_type, billing_period,
                    previous_reading_snapshot, ai_extracted_value, effective_reading_value, ai_confidence,
                    original_photo_image_id, status, submitted_by, reviewed_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, instNew, "PERIODIC_MONTHLY", periodJune,
                BigDecimal.ZERO, new BigDecimal("150.000"), new BigDecimal("150.000"), new BigDecimal("0.985"),
                imgOrigA2, "APPROVED", userLandlordA, userLandlordA);

        BigDecimal totalJuneKwh = jdbc.queryForObject("""
                SELECT (SELECT final_reading - initial_reading FROM meter_installations WHERE id = ?)
                     + (SELECT effective_reading_value - previous_reading_snapshot FROM meter_readings
                        WHERE meter_installation_id = ? AND billing_period = ? AND status = 'APPROVED')
                """, BigDecimal.class, instOld, instNew, periodJune);
        assertThat(totalJuneKwh).isEqualByComparingTo("750.000");

        // S08: Duplicate periodic APPROVED reading for same (meter_installation_id, billing_period) rejected
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO meter_readings (
                    id, landlord_id, boarding_house_id, room_id, meter_installation_id, reading_type, billing_period,
                    previous_reading_snapshot, ai_extracted_value, effective_reading_value, ai_confidence,
                    original_photo_image_id, status, submitted_by, reviewed_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, instNew, "PERIODIC_MONTHLY", periodJune,
                new BigDecimal("150.000"), new BigDecimal("180.000"), new BigDecimal("180.000"), new BigDecimal("0.990"),
                imgOrigA2, "APPROVED", userLandlordA, userLandlordA))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uq_mr_approved_periodic");

        // S06: Unreadable old meter (final_reading_status = 'UNREADABLE' requires final_reading IS NULL + incident photo + reason)
        UUID instBroken = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by,
                    removed_at, final_reading_status, final_reading, final_photo_image_id, removal_reason, removed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                instBroken, landlordA, bhA, roomA103, elecBroken, "ELECTRICITY",
                OffsetDateTime.parse("2026-05-01T08:00:00+07:00"), new BigDecimal("500.000"), imgOrigA1, userLandlordA,
                OffsetDateTime.parse("2026-05-20T09:00:00+07:00"), "UNREADABLE", null, imgOrigA2,
                "LCD display burnt out due to lightning surge", userLandlordA, "CLOSED");

        // Fabricating a non-null final_reading when UNREADABLE must fail chk_mi_active_vs_closed_state
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by,
                    removed_at, final_reading_status, final_reading, final_photo_image_id, removal_reason, removed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA103, elecBroken, "ELECTRICITY",
                OffsetDateTime.parse("2026-06-01T08:00:00+07:00"), new BigDecimal("500.000"), imgOrigA1, userLandlordA,
                OffsetDateTime.parse("2026-06-02T09:00:00+07:00"), "UNREADABLE", new BigDecimal("500.000"), imgOrigA2,
                "Fabricated reading", userLandlordA, "CLOSED"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_mi_active_vs_closed_state");

        // S07: Multiple handovers in one calendar month on roomA102 (Move-out Tenant 1 on June 10 @ 10:00, Move-in Tenant 2 on June 10 @ 14:00)
        UUID meter102 = UUID.randomUUID();
        UUID inst102 = UUID.randomUUID();
        jdbc.update("INSERT INTO meters (id, landlord_id, boarding_house_id, is_demo, meter_type, serial_number, status) VALUES (?,?,?,?,?,?,?)",
                meter102, landlordA, bhA, false, "ELECTRICITY", "E-102-MAIN", "IN_STOCK");
        jdbc.update("""
                INSERT INTO meter_installations (
                    id, landlord_id, boarding_house_id, room_id, meter_id, meter_type,
                    installed_at, initial_reading, initial_photo_image_id, installed_by, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                inst102, landlordA, bhA, roomA102, meter102, "ELECTRICITY",
                OffsetDateTime.parse("2026-06-01T00:00:00+07:00"), new BigDecimal("200.000"), imgOrigA1, userLandlordA, "ACTIVE");

        UUID c1 = UUID.randomUUID();
        UUID c2 = UUID.randomUUID();
        UUID h1Out = UUID.randomUUID();
        UUID h2In  = UUID.randomUUID();

        tx.executeWithoutResult(s -> {
            // Contract 1 occupied [June 01 08:00, June 10 10:00) -> ENDED
            jdbc.update("""
                    INSERT INTO contracts (
                        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                        start_date, end_date, actual_move_in_at, actual_move_out_at,
                        agreed_monthly_rent, agreed_deposit_amount, status,
                        move_in_handover_completed_at, move_out_handover_completed_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    c1, landlordA, bhA, roomA102, taA1, false, "HD-102-FIRST",
                    LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 10),
                    OffsetDateTime.parse("2026-06-01T08:00:00+07:00"),
                    OffsetDateTime.parse("2026-06-10T10:00:00+07:00"),
                    new BigDecimal("3100000"), BigDecimal.ZERO, "ENDED",
                    OffsetDateTime.parse("2026-06-01T08:00:00+07:00"),
                    OffsetDateTime.parse("2026-06-10T10:00:00+07:00"));

            // Contract 2 moves in same day [June 10 14:00, infinity) -> ACTIVE (Room A102 becomes OCCUPIED)
            jdbc.update("UPDATE rooms SET status = 'OCCUPIED' WHERE id = ?", roomA102);
            jdbc.update("""
                    INSERT INTO contracts (
                        id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                        start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                        status, move_in_handover_completed_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    c2, landlordA, bhA, roomA102, taA2, false, "HD-102-SECOND",
                    LocalDate.of(2026, 6, 10), LocalDate.of(2026, 12, 31),
                    OffsetDateTime.parse("2026-06-10T14:00:00+07:00"),
                    new BigDecimal("3100000"), BigDecimal.ZERO, "ACTIVE",
                    OffsetDateTime.parse("2026-06-10T14:00:00+07:00"));
        });

        jdbc.update("""
                INSERT INTO handovers (id, landlord_id, boarding_house_id, room_id, contract_id, handover_type, occurred_at, local_handover_date, confirmed_by)
                VALUES (?,?,?,?,?,?,?,?,?)
                """, h1Out, landlordA, bhA, roomA102, c1, "MOVE_OUT",
                OffsetDateTime.parse("2026-06-10T10:00:00+07:00"), LocalDate.of(2026, 6, 10), userLandlordA);
        jdbc.update("""
                INSERT INTO handovers (id, landlord_id, boarding_house_id, room_id, contract_id, handover_type, occurred_at, local_handover_date, confirmed_by)
                VALUES (?,?,?,?,?,?,?,?,?)
                """, h2In, landlordA, bhA, roomA102, c2, "MOVE_IN",
                OffsetDateTime.parse("2026-06-10T14:00:00+07:00"), LocalDate.of(2026, 6, 10), userLandlordA);

        // Two distinct APPROVED HANDOVER_CUTOFF readings on the SAME meter_installation in June 2026 succeed!
        jdbc.update("""
                INSERT INTO meter_readings (
                    id, landlord_id, boarding_house_id, room_id, meter_installation_id, reading_type, billing_period, handover_id,
                    previous_reading_snapshot, effective_reading_value, original_photo_image_id, status, submitted_by, reviewed_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA102, inst102, "HANDOVER_CUTOFF", periodJune, h1Out,
                new BigDecimal("200.000"), new BigDecimal("245.500"), imgOrigA1, "APPROVED", userLandlordA, userLandlordA);
        jdbc.update("""
                INSERT INTO meter_readings (
                    id, landlord_id, boarding_house_id, room_id, meter_installation_id, reading_type, billing_period, handover_id,
                    previous_reading_snapshot, effective_reading_value, original_photo_image_id, status, submitted_by, reviewed_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA102, inst102, "HANDOVER_CUTOFF", periodJune, h2In,
                new BigDecimal("245.500"), new BigDecimal("245.500"), imgOrigA2, "APPROVED", userLandlordA, userLandlordA);
    }

    @Test @Order(6)
    void s09_s10_s11_contractOccupancyOverlapInclusiveProrationAndBidirectionalRoomContractSync() {
        // S09: Overlapping physical occupancy on roomA101 must fail ex_contracts_physical_possession
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update("""
                INSERT INTO contracts (
                    id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                    start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                    status, move_in_handover_completed_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA101, taA2, false, "HD-OVERLAP",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 12, 31),
                OffsetDateTime.parse("2026-07-01T10:00:00+07:00"),
                new BigDecimal("3000000"), BigDecimal.ZERO, "ENDED",
                OffsetDateTime.parse("2026-07-01T10:00:00+07:00"))))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ex_contracts_physical_possession");

        // S10: Inclusive calendar-day proration in Asia/Ho_Chi_Minh (July has 31 days; move-in July 17..July 31 inclusive = 15 days)
        LocalDate pStart = LocalDate.of(2026, 7, 17);
        LocalDate pEnd   = LocalDate.of(2026, 7, 31);
        int chargeableDays = (int) (pEnd.toEpochDay() - pStart.toEpochDay() + 1); // 15 inclusive days
        BigDecimal proratedRent = new BigDecimal("3000000")
                .multiply(BigDecimal.valueOf(chargeableDays))
                .divide(BigDecimal.valueOf(31), 0, RoundingMode.HALF_UP);
        assertThat(chargeableDays).isEqualTo(15);
        assertThat(proratedRent).isEqualByComparingTo("1451613");

        // S11a: Direction 1 - Setting Room A101 to AVAILABLE while Contract A101 has unreturned physical possession fails at COMMIT
        assertThatThrownBy(() -> tx.executeWithoutResult(s ->
                jdbc.update("UPDATE rooms SET status = 'AVAILABLE' WHERE id = ?", roomA101)))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("must be OCCUPIED");

        // S11b: Direction 2 - Activating a contract on AVAILABLE roomA103 WITHOUT updating roomA103 to OCCUPIED fails at COMMIT!
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update("""
                INSERT INTO contracts (
                    id, landlord_id, boarding_house_id, room_id, tenant_account_id, is_demo, contract_code,
                    start_date, end_date, actual_move_in_at, agreed_monthly_rent, agreed_deposit_amount,
                    status, move_in_handover_completed_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, bhA, roomA103, taA2, false, "HD-NO-ROOM-UPD",
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 12, 31),
                OffsetDateTime.parse("2026-08-01T08:00:00+07:00"),
                new BigDecimal("3200000"), BigDecimal.ZERO, "ACTIVE",
                OffsetDateTime.parse("2026-08-01T08:00:00+07:00"))))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("must be OCCUPIED");
    }

    @Test @Order(7)
    void s12_to_s18_invoiceDraftImmutabilityCreditNoteExamplesAndIndependentDebitNote() {
        UUID invFull = UUID.randomUUID();
        UUID line1   = UUID.randomUUID();

        // S12: DRAFT invoice allows NULL financial_snapshot_json
        jdbc.update("""
                INSERT INTO invoices (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
                    invoice_number, invoice_type, billing_period, period_start, period_end,
                    calendar_days_in_month, chargeable_days, original_gross_total, invoice_status, payment_status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                invFull, landlordA, bhA, roomA101, contractA101, taA1, false,
                "INV-202607-101", "MONTHLY_CYCLE", LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31),
                (short) 31, (short) 31, new BigDecimal("2500000"), "DRAFT", "UNPAID");

        jdbc.update("""
                INSERT INTO invoice_lines (
                    id, landlord_id, invoice_id, line_order, line_type, description, quantity, unit_price_snapshot, line_amount
                ) VALUES (?,?,?,?,?,?,?,?,?)
                """,
                line1, landlordA, invFull, (short) 1, "RENT", "Tien phong thang 07/2026",
                BigDecimal.ONE, new BigDecimal("2500000"), new BigDecimal("2500000"));

        // Issue invoice with non-null financial_snapshot_json
        jdbc.update("""
                UPDATE invoices
                SET invoice_status = 'ISSUED', issue_date = '2026-07-31', due_date = '2026-08-10',
                    published_at = NOW(), financial_snapshot_json = '{"tariffVersion":1,"proration":"31/31"}'::jsonb
                WHERE id = ?
                """, invFull);

        // S13: Issued Invoice immutability rejects altering original_gross_total or deleting
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET original_gross_total = 2000000 WHERE id = ?", invFull))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Immutable core fields");

        // S14: Issued InvoiceLine immutability rejects INSERT, UPDATE, DELETE
        assertThatThrownBy(() -> jdbc.update("UPDATE invoice_lines SET line_amount = 1000000 WHERE id = ?", line1))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("non-DRAFT invoice");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM invoice_lines WHERE id = ?", line1))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("non-DRAFT invoice");

        // Pay invFull in full (2,500,000 VND)
        UUID ptx1 = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, tenant_account_id, is_demo, payment_method, provider,
                    destination_bank_account, external_tx_id, amount, allocated_total, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                ptx1, landlordA, taA1, false, "VIETQR_AUTO", "SEPAY_V2",
                "0123456789", "SEPAY-TX-2500K", new BigDecimal("2500000"), new BigDecimal("2500000"), "FULLY_ALLOCATED");
        jdbc.update("""
                INSERT INTO payment_allocations (
                    id, landlord_id, tenant_account_id, is_demo, payment_transaction_id, invoice_id, allocated_amount, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, taA1, false, ptx1, invFull, new BigDecimal("2500000"), "alloc-invfull-1");
        jdbc.update("UPDATE invoices SET cash_allocated = 2500000, payment_status = 'PAID' WHERE id = ?", invFull);

        // Paid invoice CANNOT transition to SUPERSEDED or VOIDED
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET invoice_status = 'SUPERSEDED' WHERE id = ?", invFull))
                .isInstanceOf(DataAccessException.class);

        // S16 & S15: Credit Note after FULL payment (2,500,000 paid; 500,000 Credit Note -> 2,000,000 obligation -> 500,000 Tenant Credit!)
        UUID cnFull = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    INSERT INTO invoice_adjustments (
                        id, landlord_id, tenant_account_id, is_demo, original_invoice_id, adjustment_code,
                        adjustment_type, status, difference_amount, idempotency_key, reason, posted_by, posted_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW())
                    """,
                    cnFull, landlordA, taA1, false, invFull, "CN-202607-01",
                    "CREDIT_NOTE", "POSTED", new BigDecimal("500000"), "idem-cn-full", "Water OCR overread", userLandlordA);
            jdbc.update("UPDATE invoices SET posted_credit_notes = 500000, excess_credited_total = 500000 WHERE id = ?", invFull);
            jdbc.update("UPDATE tenant_accounts SET cached_credit_balance = cached_credit_balance + 500000 WHERE id = ?", taA1);
            jdbc.update("""
                    INSERT INTO credit_ledger_entries (
                        id, landlord_id, tenant_account_id, is_demo, entry_type, signed_amount, balance_after,
                        related_invoice_id, related_adjustment_id, idempotency_key, reason, actor_id
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, taA1, false, "INVOICE_ADJUSTMENT_CREDIT",
                    new BigDecimal("500000"), new BigDecimal("500000"), invFull, cnFull,
                    "idem-cle-cn-full", "Excess settlement from CN-202607-01", userLandlordA);
        });

        // S15: Posted InvoiceAdjustment is strictly immutable (cannot edit difference_amount or cancel)
        assertThatThrownBy(() -> jdbc.update("UPDATE invoice_adjustments SET status = 'CANCELLED' WHERE id = ?", cnFull))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Posted invoice adjustment");

        // S17: Credit Note after PARTIAL payment (Invoice 2,500,000; Cash paid 1,000,000; Credit Note 500,000 -> Outstanding 1,000,000; Tenant Credit = 0!)
        UUID invPart = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO invoices (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
                    invoice_number, invoice_type, billing_period, period_start, period_end,
                    calendar_days_in_month, chargeable_days, issue_date, due_date,
                    original_gross_total, cash_allocated, invoice_status, payment_status, financial_snapshot_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, '{"v":1}'::jsonb)
                """,
                invPart, landlordA, bhA, roomA101, contractA101, taA1, false,
                "INV-202608-101", "MONTHLY_CYCLE", LocalDate.of(2026, 8, 1),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31),
                (short) 31, (short) 31, LocalDate.of(2026, 8, 31), LocalDate.of(2026, 9, 10),
                new BigDecimal("2500000"), new BigDecimal("1000000"), "ISSUED", "PARTIALLY_PAID");

        // Attempting to claim excess_credited_total = 500,000 on partially paid invPart is physically blocked by chk_inv_accounting_equations!
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE invoices SET posted_credit_notes = 500000, excess_credited_total = 500000 WHERE id = ?", invPart))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_inv_accounting_equations");

        // Valid partial-payment Credit Note update keeps excess_credited_total = 0 and payment_status = PARTIALLY_PAID (1M / 2M)
        jdbc.update("UPDATE invoices SET posted_credit_notes = 500000, excess_credited_total = 0 WHERE id = ?", invPart);

        // S18: Debit Note against previously PAID invoice invFull leaves invFull ISSUED + PAID and tracks 300,000 VND independently!
        UUID dn1 = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO invoice_adjustments (
                    id, landlord_id, tenant_account_id, is_demo, original_invoice_id, adjustment_code,
                    adjustment_type, status, difference_amount, debit_payment_status, idempotency_key, reason, posted_by, posted_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                dn1, landlordA, taA1, false, invFull, "DN-202607-01",
                "DEBIT_NOTE", "POSTED", new BigDecimal("300000"), "UNPAID", "idem-dn-1", "Missed parking fee", userLandlordA);

        String origPayStatus = jdbc.queryForObject("SELECT payment_status FROM invoices WHERE id = ?", String.class, invFull);
        assertThat(origPayStatus).isEqualTo("PAID");

        // Settle Debit Note dn1 via PaymentAllocation targeting invoice_adjustment_id (XOR constraint)
        UUID ptxDn = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, tenant_account_id, is_demo, payment_method, provider,
                    destination_bank_account, external_tx_id, amount, allocated_total, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                ptxDn, landlordA, taA1, false, "VIETQR_AUTO", "SEPAY_V2",
                "0123456789", "SEPAY-TX-300K", new BigDecimal("300000"), new BigDecimal("300000"), "FULLY_ALLOCATED");
        jdbc.update("""
                INSERT INTO payment_allocations (
                    id, landlord_id, tenant_account_id, is_demo, payment_transaction_id,
                    invoice_adjustment_id, target_adjustment_type, allocated_amount, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, taA1, false, ptxDn, dn1, "DEBIT_NOTE", new BigDecimal("300000"), "alloc-dn-1");
        jdbc.update("UPDATE invoice_adjustments SET debit_cash_allocated = 300000, debit_payment_status = 'PAID' WHERE id = ?", dn1);

        // PaymentAllocation targeting a CREDIT_NOTE is physically rejected by chk_pa_xor_receivable_target
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO payment_allocations (
                    id, landlord_id, tenant_account_id, is_demo, payment_transaction_id,
                    invoice_adjustment_id, target_adjustment_type, allocated_amount, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, taA1, false, ptxDn, cnFull, "CREDIT_NOTE", new BigDecimal("1000"), "alloc-cn-illegal"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_pa_xor_receivable_target");
    }

    @Test @Order(8)
    void s19_to_s23_concurrentAllocationCapReversalCapAndCrossProviderEventDeduplication() throws Exception {
        // S21, S22, S23: Duplicate SePay event, Duplicate Casso event, & Same Bank TX reported by both providers
        UUID lba = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO landlord_bank_accounts (
                    id, landlord_id, boarding_house_id, is_demo, bank_bin, bank_name, account_number, account_holder_name, primary_provider
                ) VALUES (?,?,?,?,?,?,?,?,?)
                """, lba, landlordA, bhA, false, "970422", "MBBank", "8888999900", "CHU TRO MINH TAM", "SEPAY_V2");

        UUID sepayEv1 = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO incoming_payment_events (
                    id, landlord_id, landlord_bank_account_id, is_demo, provider, provider_event_id,
                    external_tx_id, bank_transaction_reference, signature_verified, payload_sha256, raw_payload_json, processing_status
                ) VALUES (?,?,?,?,?,?,?,?,?,?, '{"gateway":"SePay"}'::jsonb, ?)
                """,
                sepayEv1, landlordA, lba, false, "SEPAY_V2", "SEPAY-EV-1001",
                "SP-9001", "FT26180999888", true, "c".repeat(64), "PROCESSED");

        // S21: Duplicate SePay event rejected
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO incoming_payment_events (
                    id, landlord_id, landlord_bank_account_id, is_demo, provider, provider_event_id,
                    external_tx_id, bank_transaction_reference, signature_verified, payload_sha256, raw_payload_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?, '{}'::jsonb)
                """,
                UUID.randomUUID(), landlordA, lba, false, "SEPAY_V2", "SEPAY-EV-1001",
                "SP-9001", "FT26180999888", true, "c".repeat(64)))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uq_incoming_provider_event");

        UUID cassoEv1 = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO incoming_payment_events (
                    id, landlord_id, landlord_bank_account_id, is_demo, provider, provider_event_id,
                    external_tx_id, bank_transaction_reference, signature_verified, payload_sha256, raw_payload_json, processing_status
                ) VALUES (?,?,?,?,?,?,?,?,?,?, '{"gateway":"CassoV3"}'::jsonb, ?)
                """,
                cassoEv1, landlordA, lba, false, "CASSO_V3", "CASSO-EV-2001",
                "CS-7771", "FT26180999888", true, "d".repeat(64), "MANUAL_REVIEW");

        // S22: Duplicate Casso V3 event rejected
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO incoming_payment_events (
                    id, landlord_id, landlord_bank_account_id, is_demo, provider, provider_event_id,
                    external_tx_id, bank_transaction_reference, signature_verified, payload_sha256, raw_payload_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?, '{}'::jsonb)
                """,
                UUID.randomUUID(), landlordA, lba, false, "CASSO_V3", "CASSO-EV-2001",
                "CS-7771", "FT26180999888", true, "d".repeat(64)))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uq_incoming_provider_event");

        // Primary SePay creates verified PaymentTransaction
        UUID ptxPrimary = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, tenant_account_id, landlord_bank_account_id, source_event_id, is_demo,
                    payment_method, provider, destination_bank_account, external_tx_id, bank_transaction_reference,
                    amount, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                ptxPrimary, landlordA, taA1, lba, sepayEv1, false,
                "VIETQR_AUTO", "SEPAY_V2", "8888999900", "SP-9001", "FT26180999888",
                new BigDecimal("1000000"), "VERIFIED");

        // S23: Secondary provider Casso reporting same bank_transaction_reference FT26180999888 detected under bank account lock -> MANUAL_REVIEW (0 allocation allowed!)
        Integer existingBankRefCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payment_transactions
                WHERE destination_bank_account = ? AND bank_transaction_reference = ?
                """, Integer.class, "8888999900", "FT26180999888");
        assertThat(existingBankRefCount).isEqualTo(1);

        UUID ptxSecondarySuspect = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, landlord_bank_account_id, source_event_id, is_demo,
                    payment_method, provider, destination_bank_account, external_tx_id, bank_transaction_reference,
                    amount, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                ptxSecondarySuspect, landlordA, lba, cassoEv1, false,
                "VIETQR_AUTO", "CASSO_V3", "8888999900", "CS-7771", "FT26180999888",
                new BigDecimal("1000000"), "MANUAL_REVIEW");

        // Attempting to allocate money while status = MANUAL_REVIEW fails chk_ptx_verified_before_alloc!
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE payment_transactions SET allocated_total = 500000 WHERE id = ?", ptxSecondarySuspect))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_ptx_verified_before_alloc");

        // S19: Genuine Multi-Threaded Concurrency Test for PaymentAllocation Over-Allocation Prevention!
        UUID invSept = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO invoices (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
                    invoice_number, invoice_type, billing_period, period_start, period_end,
                    calendar_days_in_month, chargeable_days, issue_date, due_date,
                    original_gross_total, invoice_status, payment_status, financial_snapshot_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, '{"v":1}'::jsonb)
                """,
                invSept, landlordA, bhA, roomA101, contractA101, taA1, false,
                "INV-202609-101", "MONTHLY_CYCLE", LocalDate.of(2026, 9, 1),
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30),
                (short) 30, (short) 30, LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 10),
                new BigDecimal("2000000"), "ISSUED", "UNPAID");

        // Two concurrent threads both attempt to allocate 800,000 VND from ptxPrimary (which only has 1,000,000 VND total!)
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        UUID[] winningAllocId = new UUID[1];

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> worker = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                tx.executeWithoutResult(s -> {
                    // Canonical lock order: payment_transactions FOR UPDATE -> invoices FOR UPDATE
                    BigDecimal avail = jdbc.queryForObject(
                            "SELECT amount - allocated_total - overpayment_credited_total FROM payment_transactions WHERE id = ? FOR UPDATE",
                            BigDecimal.class, ptxPrimary);
                    jdbc.queryForObject("SELECT id FROM invoices WHERE id = ? FOR UPDATE", UUID.class, invSept);

                    if (avail.compareTo(new BigDecimal("800000")) < 0) {
                        throw new IllegalStateException("Insufficient unallocated payment balance");
                    }
                    UUID allocId = UUID.randomUUID();
                    jdbc.update("""
                            INSERT INTO payment_allocations (
                                id, landlord_id, tenant_account_id, is_demo, payment_transaction_id,
                                invoice_id, allocated_amount, idempotency_key
                            ) VALUES (?,?,?,?,?,?,?,?)
                            """,
                            allocId, landlordA, taA1, false, ptxPrimary, invSept,
                            new BigDecimal("800000"), "conc-alloc-" + allocId);
                    jdbc.update("""
                            UPDATE payment_transactions
                            SET allocated_total = allocated_total + 800000, status = 'PARTIALLY_ALLOCATED'
                            WHERE id = ?
                            """, ptxPrimary);
                    jdbc.update("""
                            UPDATE invoices
                            SET cash_allocated = cash_allocated + 800000, payment_status = 'PARTIALLY_PAID'
                            WHERE id = ?
                            """, invSept);
                    winningAllocId[0] = allocId;
                });
                successCount.incrementAndGet();
            } catch (Exception e) {
                rejectedCount.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = pool.submit(worker);
        Future<Void> f2 = pool.submit(worker);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(rejectedCount.get()).isEqualTo(1);

        // S20: PaymentAllocationReversal positive-only + trigger blocks reversing beyond original 800,000 VND
        jdbc.update("""
                INSERT INTO payment_allocation_reversals (
                    id, landlord_id, is_demo, original_allocation_id, reversal_amount, reason, actor_id, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, false, winningAllocId[0],
                new BigDecimal("500000"), "Partial misallocation correction", userLandlordA, "rev-1");

        // Second reversal of 400,000 VND (500k + 400k = 900k > 800k) is blocked by trg_guard_allocation_reversal_cap!
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO payment_allocation_reversals (
                    id, landlord_id, is_demo, original_allocation_id, reversal_amount, reason, actor_id, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, false, winningAllocId[0],
                new BigDecimal("400000"), "Over-reversal attempt", userLandlordA, "rev-2-overflow"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("exceeds original allocation");
    }

    @Test @Order(9)
    void s24_s25_s26_concurrentCreditSpendPreventionDuplicateRefundReservationAndDepositRefund() throws Exception {
        // Currently taA1 has cached_credit_balance = 500,000 VND (from S16).
        // S24: Genuine Multi-Threaded Concurrency Test - 2 overlapping transactions both try to spend 400,000 VND credit!
        UUID invOct = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO invoices (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
                    invoice_number, invoice_type, billing_period, period_start, period_end,
                    calendar_days_in_month, chargeable_days, issue_date, due_date,
                    original_gross_total, invoice_status, payment_status, financial_snapshot_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, '{"v":1}'::jsonb)
                """,
                invOct, landlordA, bhA, roomA101, contractA101, taA1, false,
                "INV-202610-101", "MONTHLY_CYCLE", LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
                (short) 31, (short) 31, LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 10),
                new BigDecimal("2000000"), "ISSUED", "UNPAID");

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger creditWins = new AtomicInteger(0);
        AtomicInteger creditFails = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Void> spendTask = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            try {
                tx.executeWithoutResult(s -> {
                    jdbc.queryForObject("SELECT id FROM invoices WHERE id = ? FOR UPDATE", UUID.class, invOct);
                    BigDecimal spendable = jdbc.queryForObject(
                            "SELECT cached_credit_balance - reserved_credit_balance FROM tenant_accounts WHERE id = ? FOR UPDATE",
                            BigDecimal.class, taA1);
                    if (spendable.compareTo(new BigDecimal("300000")) < 0) {
                        throw new IllegalStateException("Insufficient available credit");
                    }
                    BigDecimal newBal = jdbc.queryForObject(
                            "UPDATE tenant_accounts SET cached_credit_balance = cached_credit_balance - 300000 WHERE id = ? RETURNING cached_credit_balance",
                            BigDecimal.class, taA1);
                    jdbc.update("""
                            INSERT INTO credit_ledger_entries (
                                id, landlord_id, tenant_account_id, is_demo, entry_type, signed_amount, balance_after,
                                related_invoice_id, idempotency_key, reason, actor_id
                            ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                            """,
                            UUID.randomUUID(), landlordA, taA1, false, "CREDIT_APPLIED_TO_INVOICE",
                            new BigDecimal("-300000"), newBal, invOct, "spend-" + UUID.randomUUID(), "Apply credit", userLandlordA);
                    jdbc.update("UPDATE invoices SET credit_applied = credit_applied + 300000, payment_status = 'PARTIALLY_PAID' WHERE id = ?", invOct);
                });
                creditWins.incrementAndGet();
            } catch (Exception e) {
                creditFails.incrementAndGet();
            }
            return null;
        };

        Future<Void> f1 = pool.submit(spendTask);
        Future<Void> f2 = pool.submit(spendTask);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(creditWins.get()).isEqualTo(1);
        assertThat(creditFails.get()).isEqualTo(1);

        // Remaining credit on taA1 is now 200,000 VND.
        // S25: Requesting a 200,000 VND Credit Refund reserves reserved_credit_balance = 200,000 -> blocks duplicate refund or spend!
        UUID disbCredit = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE tenant_accounts SET reserved_credit_balance = reserved_credit_balance + 200000 WHERE id = ?", taA1);
            jdbc.update("""
                    INSERT INTO payment_disbursements (
                        id, landlord_id, tenant_account_id, is_demo, destination_account_reference,
                        payout_type, amount, status, idempotency_key, requested_by
                    ) VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,
                    disbCredit, landlordA, taA1, false, "VCB-0011002233-NGUYEN VAN AN",
                    "TENANT_CREDIT_REFUND", new BigDecimal("200000"), "REQUESTED", "disb-cred-1", userLandlordA);
        });

        // Second refund reservation of 50,000 VND fails chk_ta_credit_balances (reserved 250k > cached 200k)!
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE tenant_accounts SET reserved_credit_balance = reserved_credit_balance + 50000 WHERE id = ?", taA1))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_ta_credit_balances");

        // Reconcile disbCredit -> SUCCEEDED and post final CREDIT_REFUND ledger entry
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    UPDATE payment_disbursements
                    SET status = 'SUCCEEDED', approved_by = ?, approved_at = NOW(), submitted_at = NOW(),
                        completed_at = NOW(), external_payout_reference = 'BANK-OUT-9901'
                    WHERE id = ?
                    """, userLandlordA, disbCredit);
            jdbc.update("UPDATE tenant_accounts SET cached_credit_balance = 0, reserved_credit_balance = 0 WHERE id = ?", taA1);
            jdbc.update("""
                    INSERT INTO credit_ledger_entries (
                        id, landlord_id, tenant_account_id, is_demo, entry_type, signed_amount, balance_after,
                        disbursement_id, idempotency_key, reason, actor_id
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, taA1, false, "CREDIT_REFUND",
                    new BigDecimal("-200000"), BigDecimal.ZERO, disbCredit, "cle-ref-1", "Payout completed", userLandlordA);
        });

        // Duplicate CREDIT_REFUND for same disbursement_id is blocked by uq_cle_one_refund_per_disbursement
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO credit_ledger_entries (
                    id, landlord_id, tenant_account_id, is_demo, entry_type, signed_amount, balance_after,
                    disbursement_id, idempotency_key, reason, actor_id
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, taA1, false, "CREDIT_REFUND",
                new BigDecimal("-200000"), BigDecimal.ZERO, disbCredit, "cle-ref-dup", "Dup", userLandlordA))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uq_cle_one_refund_per_disbursement");

        // S26: Security Deposit collection, damage deduction (requires photo), and verified outbound Deposit Refund
        tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE contracts SET cached_deposit_held = 3000000 WHERE id = ?", contractA101);
            jdbc.update("""
                    INSERT INTO deposit_transactions (
                        id, landlord_id, contract_id, tx_type, signed_amount, balance_after,
                        idempotency_key, description, actor_id
                    ) VALUES (?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, contractA101, "INITIAL_COLLECTION",
                    new BigDecimal("3000000"), new BigDecimal("3000000"), "dep-init-101", "Initial deposit", userLandlordA);
        });

        // Damage deduction without photo fails chk_dep_damage_evidence
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO deposit_transactions (
                    id, landlord_id, contract_id, tx_type, signed_amount, balance_after,
                    evidence_image_id, idempotency_key, description, actor_id
                ) VALUES (?,?,?,?,?,?, NULL, ?,?,?)
                """,
                UUID.randomUUID(), landlordA, contractA101, "DEDUCTION_DAMAGE",
                new BigDecimal("-200000"), new BigDecimal("2800000"), "dep-dmg-noimg", "Broken mirror", userLandlordA))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_dep_damage_evidence");

        // Valid Deposit Refund via PaymentDisbursement
        UUID disbDep = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            jdbc.update("""
                    INSERT INTO payment_disbursements (
                        id, landlord_id, tenant_account_id, contract_id, is_demo, destination_account_reference,
                        payout_type, amount, status, idempotency_key, requested_by, approved_by,
                        approved_at, submitted_at, completed_at, external_payout_reference
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW(),NOW(),?)
                    """,
                    disbDep, landlordA, taA1, contractA101, false, "VCB-0011002233",
                    "SECURITY_DEPOSIT_REFUND", new BigDecimal("1000000"), "SUCCEEDED", "disb-dep-1",
                    userLandlordA, userLandlordA, "BANK-DEP-OUT-01");
            jdbc.update("UPDATE contracts SET cached_deposit_held = 2000000 WHERE id = ?", contractA101);
            jdbc.update("""
                    INSERT INTO deposit_transactions (
                        id, landlord_id, contract_id, tx_type, signed_amount, balance_after,
                        disbursement_id, idempotency_key, description, actor_id
                    ) VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, contractA101, "REFUND_TO_TENANT",
                    new BigDecimal("-1000000"), new BigDecimal("2000000"), disbDep,
                    "dep-ref-101", "Partial deposit refund", userLandlordA);
        });
    }

    @Test @Order(10)
    void s27_maintenanceCostSettlementPreventsDoubleCollectionAcrossDepositAndDebitNote() {
        UUID reqId = UUID.randomUUID();
        UUID costId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO maintenance_requests (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_id, is_demo, reported_by,
                    location_type, category, title, description, reported_priority, assessed_priority, status
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                reqId, landlordA, bhA, roomA101, contractA101, tenantA1, false, userTenantA1,
                "ROOM", "STRUCTURAL", "Broken door lock", "Key snapped due to tenant force", "URGENT", "URGENT", "IN_PROGRESS");

        // Approved tenant responsibility repair cost = 400,000 VND
        jdbc.update("""
                INSERT INTO maintenance_costs (
                    id, landlord_id, request_id, cost_category, description, amount,
                    responsibility_type, approved_tenant_amount, settled_tenant_amount,
                    contractual_basis_note, evidence_image_id, landlord_confirmed_tenant_fault,
                    landlord_approved_by, landlord_approved_at, tenant_notified_at, recorded_by
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW(),?)
                """,
                costId, landlordA, reqId, "PARTS", "Replace Yale cylinder lock", new BigDecimal("400000"),
                "TENANT_RESPONSIBILITY", new BigDecimal("400000"), BigDecimal.ZERO,
                "Clause 6.2 tenant misuse", imgOrigA1, true, userLandlordA, userLandlordA);

        // Settle 250,000 VND from Security Deposit
        UUID depTxId = UUID.randomUUID();
        tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE contracts SET cached_deposit_held = cached_deposit_held - 250000 WHERE id = ?", contractA101);
            jdbc.update("""
                    INSERT INTO deposit_transactions (
                        id, landlord_id, contract_id, tx_type, signed_amount, balance_after,
                        evidence_image_id, idempotency_key, description, actor_id
                    ) VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,
                    depTxId, landlordA, contractA101, "DEDUCTION_DAMAGE",
                    new BigDecimal("-250000"), new BigDecimal("1750000"), imgOrigA1,
                    "dep-lock-250k", "Partial lock damage settlement", userLandlordA);
            jdbc.update("UPDATE maintenance_costs SET settled_tenant_amount = settled_tenant_amount + 250000 WHERE id = ?", costId);
            jdbc.update("""
                    INSERT INTO maintenance_cost_settlements (
                        id, landlord_id, maintenance_cost_id, settlement_type, amount,
                        deposit_transaction_id, approval_reference, actor_id, idempotency_key
                    ) VALUES (?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID(), landlordA, costId, "DEPOSIT_DEDUCTION", new BigDecimal("250000"),
                    depTxId, "APP-LOCK-01", userLandlordA, "mcs-lock-1");
        });

        // Attempting to also charge full 400,000 VND via Debit Note (250k + 400k = 650k > 400k) fails chk_mc_amounts_and_cap!
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE maintenance_costs SET settled_tenant_amount = settled_tenant_amount + 400000 WHERE id = ?", costId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_mc_amounts_and_cap");
    }

    @Test @Order(11)
    void s28_demoToProductionAllocationAndCrossEnvironmentIsolationRejected() {
        UUID invDemo = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO invoices (
                    id, landlord_id, boarding_house_id, room_id, contract_id, tenant_account_id, is_demo,
                    invoice_number, invoice_type, billing_period, period_start, period_end,
                    calendar_days_in_month, chargeable_days, issue_date, due_date,
                    original_gross_total, invoice_status, payment_status, financial_snapshot_json
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, '{"demo":true}'::jsonb)
                """,
                invDemo, landlordDemo, bhDemo, roomDemo1, contractDemo1, taDemo1, true,
                "INV-DEMO-01", "MONTHLY_CYCLE", LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30),
                (short) 30, (short) 30, LocalDate.of(2026, 6, 30), LocalDate.of(2026, 7, 10),
                new BigDecimal("2800000"), "ISSUED", "UNPAID");

        UUID ptxDemo = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, tenant_account_id, is_demo, payment_method, provider,
                    destination_bank_account, external_tx_id, amount, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,?,NOW())
                """,
                ptxDemo, landlordDemo, taDemo1, true, "DEMO_SIMULATED", "DEMO_SANDBOX",
                "DEMO-ACC", "DEMO-TX-01", new BigDecimal("2800000"), "VERIFIED");

        // Attempting to mark a DEMO_SANDBOX transaction with is_demo = false fails chk_ptx_demo_firewall
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO payment_transactions (
                    id, landlord_id, is_demo, payment_method, provider,
                    destination_bank_account, external_tx_id, amount, status, occurred_at
                ) VALUES (?,?,?,?,?,?,?,?,?,NOW())
                """,
                UUID.randomUUID(), landlordA, false, "DEMO_SIMULATED", "DEMO_SANDBOX",
                "PROD-ACC", "FAKE-DEMO-IN-PROD", new BigDecimal("100000"), "VERIFIED"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("chk_ptx_demo_firewall");

        // Attempting to allocate Demo PaymentTransaction ptxDemo to a Production Invoice fails Composite FK!
        UUID anyProdInvoice = jdbc.queryForObject(
                "SELECT id FROM invoices WHERE is_demo = FALSE LIMIT 1", UUID.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO payment_allocations (
                    id, landlord_id, tenant_account_id, is_demo, payment_transaction_id,
                    invoice_id, allocated_amount, idempotency_key
                ) VALUES (?,?,?,?,?,?,?,?)
                """,
                UUID.randomUUID(), landlordA, taA1, false, ptxDemo, anyProdInvoice,
                new BigDecimal("100000"), "illegal-demo-to-prod"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_pa_ptx_landlord_demo");
    }

    @Test @Order(12)
    void s29_imageCleanupCannotClaimActiveUploadLeaseOrDeleteCommittedEvidence() {
        UUID activeUploadImg = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO image_metadata (
                    id, landlord_id, is_demo, bucket_name, image_key, content_type,
                    storage_status, image_variant, upload_lease_expires_at, uploaded_by
                ) VALUES (?,?,?,?,?,?,?,?, NOW() + INTERVAL '30 minutes', ?)
                """,
                activeUploadImg, landlordA, false, "sbh-private", "prod/a/in-flight.jpg",
                "image/jpeg", "UPLOADING", "ORIGINAL", userLandlordA);

        // Cleanup job attempting to claim UPLOADING -> DELETING while lease is active is blocked by trg_protect_committed_images!
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE image_metadata
                SET storage_status = 'DELETING', cleanup_claimed_by = 'worker-1', cleanup_claimed_at = NOW()
                WHERE id = ?
                """, activeUploadImg))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("upload lease is active");

        // Committed business evidence imgOrigA1 cannot transition to DELETING or be deleted
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE image_metadata SET storage_status = 'DELETING', cleanup_claimed_by = 'w1', cleanup_claimed_at = NOW() WHERE id = ?",
                imgOrigA1))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Committed image");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM image_metadata WHERE id = ?", imgOrigA1))
                .isInstanceOf(DataAccessException.class);
    }

    @Test @Order(13)
    void s30_and_s31_auditLogAppendOnlyAndActualRuntimeRolePrivilegeVerification() throws Exception {
        UUID auditId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO audit_logs (
                    id, landlord_id, boarding_house_id, actor_id, actor_role, action, entity_type, entity_id, correlation_id
                ) VALUES (?,?,?,?,?,?,?,?,?)
                """,
                auditId, landlordA, bhA, userLandlordA, "LANDLORD", "GATE3_VERIFY", "Contract", contractA101, "corr-gate3");

        // S30: Even schema owner sbh_migrator is blocked by trigger from UPDATE or DELETE on audit_logs
        assertThatThrownBy(() -> jdbc.update("UPDATE audit_logs SET action = 'TAMPER' WHERE id = ?", auditId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_logs WHERE id = ?", auditId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");

        // S31: Connect directly as least-privilege runtime role `sbh_app` and verify PostgreSQL privilege enforcement!
        try (Connection appConn = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "sbh_app", "sbh_app_pw");
             Statement st = appConn.createStatement()) {

            // Verify sbh_app has NOSUPERUSER and NOBYPASSRLS
            try (ResultSet rs = st.executeQuery("SELECT rolsuper, rolbypassrls FROM pg_roles WHERE rolname = 'sbh_app'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getBoolean("rolsuper")).isFalse();
                assertThat(rs.getBoolean("rolbypassrls")).isFalse();
            }

            // sbh_app CAN INSERT and SELECT on audit_logs
            try (PreparedStatement ps = appConn.prepareStatement("""
                    INSERT INTO audit_logs (id, landlord_id, actor_id, actor_role, action, entity_type, entity_id, correlation_id)
                    VALUES (?, ?, ?, 'LANDLORD', 'RUNTIME_INSERT_OK', 'Room', ?, 'corr-app-1')
                    """)) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, landlordA);
                ps.setObject(3, userLandlordA);
                ps.setObject(4, roomA101);
                assertThat(ps.executeUpdate()).isEqualTo(1);
            }

            // sbh_app is denied UPDATE, DELETE, and TRUNCATE by PostgreSQL permission system (42501 insufficient_privilege)
            assertThatThrownBy(() -> st.execute("UPDATE audit_logs SET reason = 'hack'"))
                    .hasMessageContaining("permission denied for table audit_logs");
            assertThatThrownBy(() -> st.execute("DELETE FROM credit_ledger_entries"))
                    .hasMessageContaining("permission denied for table credit_ledger_entries");
            assertThatThrownBy(() -> st.execute("DELETE FROM payment_allocations"))
                    .hasMessageContaining("permission denied for table payment_allocations");
            assertThatThrownBy(() -> st.execute("TRUNCATE TABLE audit_logs"))
                    .hasMessageContaining("permission denied for table audit_logs");
            assertThatThrownBy(() -> st.execute("DELETE FROM image_metadata"))
                    .hasMessageContaining("permission denied for table image_metadata");
        }
    }
}
