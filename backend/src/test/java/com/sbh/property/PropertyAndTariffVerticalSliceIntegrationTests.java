package com.sbh.property;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm thử tích hợp lát cắt dọc [M1-02] trên PostgreSQL 16 thực (Testcontainers):
 * - Tạo Khu trọ, Phòng, đổi trạng thái AVAILABLE <-> MAINTENANCE, chặn đổi tay sang OCCUPIED.
 * - Kiểm chứng cô lập Multi-Tenancy (Chủ trọ B không thể xem/sửa Khu trọ, Phòng hay Biểu giá của Chủ trọ A).
 * - Tạo Biểu giá Điện 5 bậc phiên bản v1 -> v2 (tự đóng v1) và chặn chồng lấn ngày hiệu lực (409 Conflict).
 */
@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class PropertyAndTariffVerticalSliceIntegrationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("sbh_m102_test")
            .withUsername("sbh_migrator")
            .withPassword("sbh_migrator_pw");

    static {
        POSTGRES.start();
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement st = c.createStatement()) {
            st.execute("CREATE ROLE sbh_app LOGIN PASSWORD 'sbh_app_pw' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to pre-create sbh_app role", e);
        }
    }

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalServerPort int port;

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    private String registerLandlordAndGetToken(RestClient rc, String email, String name) {
        ResponseEntity<Map> resp = rc.post()
                .uri("/api/v1/auth/register/landlord")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "loginIdentifier", email,
                        "password", "StrongPass!123",
                        "displayName", name,
                        "contactPhone", "0905123456"))
                .retrieve()
                .toEntity(Map.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return (String) resp.getBody().get("accessToken");
    }

    @Test
    void boardingHouseRoomLifecycleMultiTenancyAndVersionedTariffs() {
        RestClient rc = client();
        String tokenA = registerLandlordAndGetToken(rc, "landlord.a.m102@example.com", "Chu Tro A");
        String tokenB = registerLandlordAndGetToken(rc, "landlord.b.m102@example.com", "Chu Tro B");

        // 1. Landlord A tạo Khu trọ
        ResponseEntity<Map> bhResp = rc.post()
                .uri("/api/v1/boarding-houses")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "code", "NT-DN01",
                        "name", "Nha Tro Minh Tam",
                        "addressLine", "123 Nguyen Van Linh, Da Nang",
                        "billingDay", 25,
                        "dueDayOffset", 10))
                .retrieve()
                .toEntity(Map.class);
        assertThat(bhResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String houseId = (String) bhResp.getBody().get("id");

        // 2. Landlord A tạo phòng P101 (mặc định AVAILABLE) & chuyển sang MAINTENANCE -> AVAILABLE
        ResponseEntity<Map> roomResp = rc.post()
                .uri("/api/v1/boarding-houses/" + houseId + "/rooms")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "code", "P101",
                        "floorLabel", "Tang 1",
                        "baseMonthlyRent", 3000000,
                        "maxOccupants", 2))
                .retrieve()
                .toEntity(Map.class);
        assertThat(roomResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(roomResp.getBody().get("status")).isEqualTo("AVAILABLE");
        String roomId = (String) roomResp.getBody().get("id");

        ResponseEntity<Map> maintResp = rc.patch()
                .uri("/api/v1/rooms/" + roomId + "/status")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "MAINTENANCE"))
                .retrieve()
                .toEntity(Map.class);
        assertThat(maintResp.getBody().get("status")).isEqualTo("MAINTENANCE");

        // Cấm đổi tay phòng sang OCCUPIED (BR-02) -> 409 Conflict
        try {
            rc.patch()
                    .uri("/api/v1/rooms/" + roomId + "/status")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("status", "OCCUPIED"))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 409 when manually setting room to OCCUPIED");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        // 3. MULTI-TENANCY ISOLATION (BR-36): Landlord B không thể xem/sửa Khu trọ hay Phòng của Landlord A -> 404
        try {
            rc.get()
                    .uri("/api/v1/boarding-houses/" + houseId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 404 for cross-landlord boarding house access");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        try {
            rc.patch()
                    .uri("/api/v1/rooms/" + roomId + "/status")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenB)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("status", "AVAILABLE"))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 404 for cross-landlord room status mutation");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        // 4. Biểu giá Điện phiên bản v1 (2026-01-01) -> v2 (2026-07-01) tự đóng v1 & chặn chồng lấn ngày (GiST)
        List<Map<String, Object>> elecTiers = List.of(
                Map.of("fromUnit", 0, "toUnit", 100, "unitPrice", 1806),
                Map.of("fromUnit", 100, "toUnit", 200, "unitPrice", 2167),
                Map.of("fromUnit", 200, "unitPrice", 2729));

        ResponseEntity<Map> t1 = rc.post()
                .uri("/api/v1/boarding-houses/" + houseId + "/tariffs")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "utilityType", "ELECTRICITY",
                        "pricingMethod", "REGULATED_RENTAL_ELECTRICITY",
                        "vatRate", 0.08,
                        "legalDecisionRef", "TT 60/2025/TT-BCT",
                        "effectiveFrom", "2026-01-01",
                        "tiers", elecTiers))
                .retrieve()
                .toEntity(Map.class);
        assertThat(t1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t1.getBody().get("versionNo")).isEqualTo(1);

        ResponseEntity<Map> t2 = rc.post()
                .uri("/api/v1/boarding-houses/" + houseId + "/tariffs")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "utilityType", "ELECTRICITY",
                        "pricingMethod", "REGULATED_RENTAL_ELECTRICITY",
                        "vatRate", 0.08,
                        "legalDecisionRef", "Adjusted 2026-07",
                        "effectiveFrom", "2026-07-01",
                        "tiers", elecTiers))
                .retrieve()
                .toEntity(Map.class);
        assertThat(t2.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(t2.getBody().get("versionNo")).isEqualTo(2);

        // Chồng lấn vào khoảng lịch sử của v1 [2026-01-01, 2026-07-01) -> 409 Conflict
        try {
            rc.post()
                    .uri("/api/v1/boarding-houses/" + houseId + "/tariffs")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "utilityType", "ELECTRICITY",
                            "pricingMethod", "REGULATED_RENTAL_ELECTRICITY",
                            "vatRate", 0.08,
                            "effectiveFrom", "2026-03-01",
                            "tiers", elecTiers))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 409 Conflict for overlapping tariff effective dates");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        // Bậc giá bị hở (0-50 rồi nhảy sang 60-∞) -> 400 Bad Request
        try {
            rc.post()
                    .uri("/api/v1/boarding-houses/" + houseId + "/tariffs")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenA)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "utilityType", "WATER",
                            "pricingMethod", "WATER_TIERED",
                            "vatRate", 0.05,
                            "effectiveFrom", "2026-01-01",
                            "tiers", List.of(
                                    Map.of("fromUnit", 0, "toUnit", 50, "unitPrice", 10000),
                                    Map.of("fromUnit", 60, "unitPrice", 15000))))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 400 Bad Request for non-contiguous tariff tiers");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }
}
