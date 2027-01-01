package com.sbh.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
import com.sbh.notification.NotificationOutboxRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm thử tích hợp Backend M1 (Hợp đồng, Tiền cọc, Bàn giao & Báo hỏng khẩn cấp)
 * chạy trực tiếp trên PostgreSQL 16 thật (Testcontainers + Flyway V1).
 */
@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ContractAndMaintenanceVerticalSliceIntegrationTests {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("sbh_test")
            .withUsername("sbh_owner")
            .withPassword("sbh_owner_pass");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private NotificationOutboxRepository notificationOutboxRepository;

    @Test
    @SuppressWarnings("unchecked")
    void fullContractLifecycleAndEmergencyMaintenanceFlow() {
        RestClient client = RestClient.builder().baseUrl("http://localhost:" + port).build();

        // 1. Đăng ký chủ trọ & lấy JWT
        Map<String, Object> regBody = client.post()
                .uri("/api/v1/auth/register/landlord")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "loginIdentifier", "m1-owner@example.com",
                        "password", "Password123!",
                        "displayName", "Chu Tro M1",
                        "contactPhone", "0909000111"))
                .retrieve()
                .body(Map.class);
        String token = (String) regBody.get("accessToken");
        String authHeader = "Bearer " + token;

        // 2. Tạo khu trọ + phòng P101
        Map<String, Object> bh = client.post()
                .uri("/api/v1/boarding-houses")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "NT-M1", "name", "Nha Tro M1", "addressLine", "123 Le Loi, Da Nang"))
                .retrieve()
                .body(Map.class);
        String bhId = (String) bh.get("id");

        Map<String, Object> room = client.post()
                .uri("/api/v1/boarding-houses/" + bhId + "/rooms")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "P101", "floorLabel", "T1", "baseMonthlyRent", 3000000, "maxOccupants", 2))
                .retrieve()
                .body(Map.class);
        String roomId = (String) room.get("id");

        // 3. Tạo người thuê (có mã hóa CCCD AES-256-GCM)
        Map<String, Object> tenant = client.post()
                .uri("/api/v1/tenants")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fullName", "Nguyen Van A", "phone", "0911222333", "nationalId", "048200012345"))
                .retrieve()
                .body(Map.class);
        String tenantAccountId = (String) tenant.get("tenantAccountId");

        // 4. Tạo hợp đồng nháp (DRAFT) & kích hoạt nhận phòng (ACTIVE + Room -> OCCUPIED + thu cọc 3tr)
        Map<String, Object> contract = client.post()
                .uri("/api/v1/contracts")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "roomId", roomId,
                        "tenantAccountId", tenantAccountId,
                        "startDate", "2026-01-01",
                        "endDate", "2026-12-31",
                        "agreedMonthlyRent", 3000000,
                        "agreedDepositAmount", 3000000))
                .retrieve()
                .body(Map.class);
        assertThat(contract.get("status")).isEqualTo("DRAFT");
        String contractId = (String) contract.get("id");

        Map<String, Object> activated = client.post()
                .uri("/api/v1/contracts/" + contractId + "/activate")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("moveInAt", OffsetDateTime.now().minusDays(2).toString()))
                .retrieve()
                .body(Map.class);
        assertThat(activated.get("status")).isEqualTo("ACTIVE");
        assertThat(((Number) activated.get("cachedDepositHeld")).longValue()).isEqualTo(3000000L);

        // 5. Gửi báo hỏng khẩn cấp EMERGENCY (chập điện) -> kiểm tra safety notice + notification_outbox
        Map<String, Object> mrRes = client.post()
                .uri("/api/v1/maintenance-requests")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "contractId", contractId,
                        "locationType", "ROOM",
                        "category", "ELECTRICAL",
                        "title", "O cam dien boc khoi",
                        "description", "Co tia lua dien o goc phong",
                        "reportedPriority", "EMERGENCY"))
                .retrieve()
                .body(Map.class);
        Map<String, Object> mr = (Map<String, Object>) mrRes.get("request");
        assertThat(mr.get("status")).isEqualTo("SUBMITTED");
        assertThat((String) mrRes.get("emergencySafetyNotice")).contains("KHẨN CẤP AN TOÀN ĐIỆN");
        assertThat(notificationOutboxRepository.count()).isGreaterThanOrEqualTo(1);
        String mrId = (String) mr.get("id");

        // Chuyển trạng thái SUBMITTED -> ACKNOWLEDGED
        Map<String, Object> acked = client.patch()
                .uri("/api/v1/maintenance-requests/" + mrId + "/status")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("targetStatus", "ACKNOWLEDGED"))
                .retrieve()
                .body(Map.class);
        assertThat(acked.get("status")).isEqualTo("ACKNOWLEDGED");

        // Ghi chi phí vận hành (không ảnh hưởng tiền cọc)
        ResponseEntity<Map> costRes = client.post()
                .uri("/api/v1/maintenance-requests/" + mrId + "/costs")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "costCategory", "PARTS",
                        "description", "Thay o cam chong giat",
                        "amount", 150000,
                        "responsibilityType", "LANDLORD_RESPONSIBILITY"))
                .retrieve()
                .toEntity(Map.class);
        assertThat(costRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        // 6. Trả phòng: khấu trừ hư hại 200k + hoàn 2.8tr -> cọc về 0 & phòng về AVAILABLE
        Map<String, Object> movedOut = client.post()
                .uri("/api/v1/contracts/" + contractId + "/move-out")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "earlyTermination", false,
                        "damageDeductionAmount", 200000,
                        "damageReason", "Vo guong nha tam",
                        "refundRemainingDeposit", true,
                        "targetRoomStatus", "AVAILABLE",
                        "reason", "Het han hop dong"))
                .retrieve()
                .body(Map.class);
        assertThat(movedOut.get("status")).isEqualTo("ENDED");
        assertThat(((Number) movedOut.get("cachedDepositHeld")).longValue()).isEqualTo(0L);

        // Kiểm tra sổ cái cọc có đúng 3 dòng append-only (INITIAL +3tr, DAMAGE -200k, REFUND -2.8tr)
        List<Map<String, Object>> deposits = client.get()
                .uri("/api/v1/contracts/" + contractId + "/deposits")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .retrieve()
                .body(List.class);
        assertThat(deposits).hasSize(3);

        // Kiểm tra phòng P101 đã quay về AVAILABLE
        List<Map<String, Object>> availableRooms = client.get()
                .uri("/api/v1/boarding-houses/" + bhId + "/rooms?status=AVAILABLE")
                .header(HttpHeaders.AUTHORIZATION, authHeader)
                .retrieve()
                .body(List.class);
        assertThat(availableRooms).anyMatch(r -> roomId.equals(r.get("id")));
    }
}
