package com.sbh.metering;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm thử tích hợp Backend M2: Tải ảnh SHA-256, Lắp đặt & Thay đồng hồ giữa tháng (mới bắt đầu từ 0),
 * Vision AI Outbox (< 0.95 -> PENDING_REVIEW) và Duyệt chỉ số Maker-Checker.
 */
@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class MeteringAndVisionAiVerticalSliceIntegrationTests {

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

    @Test
    @SuppressWarnings("unchecked")
    void meterReplacementAndVisionAiAnomalyWorkflow() {
        RestClient client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        Map<String, Object> reg = client.post()
                .uri("/api/v1/auth/register/landlord")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("loginIdentifier", "m2-owner@example.com", "password", "Password123!", "displayName", "Chu Tro M2", "contactPhone", "0909000222"))
                .retrieve().body(Map.class);
        String auth = "Bearer " + reg.get("accessToken");

        Map<String, Object> bh = client.post().uri("/api/v1/boarding-houses")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "NT-M2", "name", "Nha Tro M2", "addressLine", "Da Nang"))
                .retrieve().body(Map.class);
        String bhId = (String) bh.get("id");

        Map<String, Object> room = client.post().uri("/api/v1/boarding-houses/" + bhId + "/rooms")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "P201", "floorLabel", "T2", "baseMonthlyRent", 3200000, "maxOccupants", 2))
                .retrieve().body(Map.class);
        String roomId = (String) room.get("id");

        String fakeJpg = Base64.getEncoder().encodeToString("meter-photo-bytes".getBytes());
        String img1 = (String) client.post().uri("/api/v1/media/originals")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("contentType", "image/jpeg", "base64Content", fakeJpg))
                .retrieve().body(Map.class).get("id");

        // 1. Đăng ký 2 đồng hồ điện (cũ & mới) và lắp đồng hồ cũ (chỉ số đầu 1000)
        String oldMeterId = (String) client.post().uri("/api/v1/boarding-houses/" + bhId + "/meters")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("meterType", "ELECTRICITY", "serialNumber", "EVN-OLD-01"))
                .retrieve().body(Map.class).get("id");
        String newMeterId = (String) client.post().uri("/api/v1/boarding-houses/" + bhId + "/meters")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("meterType", "ELECTRICITY", "serialNumber", "EVN-NEW-02"))
                .retrieve().body(Map.class).get("id");

        OffsetDateTime t1 = OffsetDateTime.now().minusDays(10);
        String oldInstId = (String) client.post().uri("/api/v1/rooms/" + roomId + "/meter-installations")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("meterId", oldMeterId, "initialReading", 1000, "initialPhotoImageId", img1, "installedAt", t1.toString()))
                .retrieve().body(Map.class).get("id");

        // 2. Thay đồng hồ giữa tháng: đồng hồ cũ chốt 1600, đồng hồ mới bắt đầu từ 0
        String newInstId = (String) client.post().uri("/api/v1/meter-installations/" + oldInstId + "/replace")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "finalReadingStatus", "READABLE",
                        "finalReading", 1600,
                        "finalPhotoImageId", img1,
                        "removalReason", "Dong ho cu quay cham",
                        "newMeterId", newMeterId,
                        "newInitialReading", 0,
                        "newInitialPhotoImageId", img1,
                        "replacedAt", OffsetDateTime.now().minusDays(3).toString()))
                .retrieve().body(Map.class).get("id");

        // 3. Nộp chỉ số cuối tháng cho đồng hồ mới -> AI đọc độ tin cậy thấp (0.82 < 0.95) -> PENDING_REVIEW
        String readingId = (String) client.post().uri("/api/v1/meter-readings")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("meterInstallationId", newInstId, "billingPeriod", "2026-06-01", "originalPhotoImageId", img1))
                .retrieve().body(Map.class).get("id");

        Map<String, Object> aiRes = client.post().uri("/api/v1/meter-readings/" + readingId + "/process-ai")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("simulatedValue", 150, "simulatedConfidence", 0.82))
                .retrieve().body(Map.class);
        assertThat(aiRes.get("status")).isEqualTo("PENDING_REVIEW");

        // 4. Chủ trọ đối chiếu ảnh gốc và duyệt thủ công -> APPROVED (150 kWh)
        Map<String, Object> approved = client.post().uri("/api/v1/meter-readings/" + readingId + "/approve")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("approvedValue", 150, "manualOverrideReason", "Da doi chieu anh goc ro net"))
                .retrieve().body(Map.class);
        assertThat(approved.get("status")).isEqualTo("APPROVED");
    }
}
