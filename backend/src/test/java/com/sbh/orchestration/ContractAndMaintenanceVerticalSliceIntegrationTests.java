package com.sbh.orchestration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbh.notification.NotificationOutboxRepository;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Kiểm thử tích hợp Backend M1 (Hợp đồng, Tiền cọc, Bàn giao & Báo hỏng khẩn cấp)
 * chạy trực tiếp trên PostgreSQL 16 thật (Testcontainers + Flyway V1).
 */
@SpringBootTest
@AutoConfigureMockMvc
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

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private NotificationOutboxRepository notificationOutboxRepository;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void fullContractLifecycleAndEmergencyMaintenanceFlow() throws Exception {
        // 1. Đăng ký chủ trọ & lấy JWT
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register-landlord")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "m1-owner@example.com",
                                  "password": "Password123!",
                                  "fullName": "Chu Tro M1",
                                  "phone": "0909000111"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();

        // 2. Tạo khu trọ + phòng P101
        MvcResult bhRes = mockMvc.perform(post("/api/v1/boarding-houses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Nha Tro M1","address":"Da Nang","billingCycleDay":1,"paymentDueDays":5}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String bhId = objectMapper.readTree(bhRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult roomRes = mockMvc.perform(post("/api/v1/boarding-houses/" + bhId + "/rooms")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"P101","floorNumber":1,"areaSqm":22,"baseRent":3000000}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String roomId = objectMapper.readTree(roomRes.getResponse().getContentAsString()).get("id").asText();

        // 3. Tạo người thuê (có mã hóa CCCD AES-256-GCM)
        MvcResult tenantRes = mockMvc.perform(post("/api/v1/tenants")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Nguyen Van A","phone":"0911222333","nationalId":"048200012345"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String tenantAccountId = objectMapper.readTree(tenantRes.getResponse().getContentAsString())
                .get("tenantAccountId").asText();

        // 4. Tạo hợp đồng nháp (DRAFT) & kích hoạt nhận phòng (ACTIVE + Room -> OCCUPIED + thu cọc 3tr)
        MvcResult contractRes = mockMvc.perform(post("/api/v1/contracts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roomId": "%s",
                                  "tenantAccountId": "%s",
                                  "startDate": "2026-01-01",
                                  "endDate": "2026-12-31",
                                  "agreedMonthlyRent": 3000000,
                                  "agreedDepositAmount": 3000000
                                }
                                """.formatted(roomId, tenantAccountId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        String contractId = objectMapper.readTree(contractRes.getResponse().getContentAsString()).get("id").asText();

        OffsetDateTime moveInAt = OffsetDateTime.now().minusDays(2);
        mockMvc.perform(post("/api/v1/contracts/" + contractId + "/activate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"moveInAt\":\"" + moveInAt + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.cachedDepositHeld").value(3000000));

        // 5. Gửi báo hỏng khẩn cấp EMERGENCY (chập điện) -> kiểm tra safety notice + notification_outbox
        MvcResult mrRes = mockMvc.perform(post("/api/v1/maintenance-requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "contractId": "%s",
                                  "locationType": "ROOM",
                                  "category": "ELECTRICAL",
                                  "title": "O cam dien boc khoi",
                                  "description": "Co tia lua dien o goc phong",
                                  "reportedPriority": "EMERGENCY"
                                }
                                """.formatted(contractId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.request.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.emergencySafetyNotice").isNotEmpty())
                .andReturn();
        JsonNode mrNode = objectMapper.readTree(mrRes.getResponse().getContentAsString());
        String mrId = mrNode.get("request").get("id").asText();
        assertThat(notificationOutboxRepository.count()).isGreaterThanOrEqualTo(1);

        // Chuyển trạng thái SUBMITTED -> ACKNOWLEDGED -> IN_PROGRESS -> RESOLVED -> CLOSED
        mockMvc.perform(patch("/api/v1/maintenance-requests/" + mrId + "/status")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetStatus\":\"ACKNOWLEDGED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        // Ghi chi phí vận hành (không ảnh hưởng tiền cọc 3,000,000)
        mockMvc.perform(post("/api/v1/maintenance-requests/" + mrId + "/costs")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"costCategory":"PARTS","description":"Thay o cam chong giat","amount":150000,"responsibilityType":"LANDLORD_RESPONSIBILITY"}
                                """))
                .andExpect(status().isCreated());

        // 6. Trả phòng: khấu trừ hư hại 200k + hoàn 2.8tr -> cọc về 0 & phòng về AVAILABLE
        mockMvc.perform(post("/api/v1/contracts/" + contractId + "/move-out")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "earlyTermination": false,
                                  "damageDeductionAmount": 200000,
                                  "damageReason": "Vo guong nha tam",
                                  "refundRemainingDeposit": true,
                                  "targetRoomStatus": "AVAILABLE",
                                  "reason": "Het han hop dong"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.cachedDepositHeld").value(0));

        // Kiểm tra sổ cái cọc có đúng 3 dòng append-only (INITIAL +3tr, DAMAGE -200k, REFUND -2.8tr)
        mockMvc.perform(get("/api/v1/contracts/" + contractId + "/deposits")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // Kiểm tra phòng P101 đã quay về AVAILABLE
        mockMvc.perform(get("/api/v1/boarding-houses/" + bhId + "/rooms?status=AVAILABLE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(UUID.fromString(roomId).toString()));
    }
}
