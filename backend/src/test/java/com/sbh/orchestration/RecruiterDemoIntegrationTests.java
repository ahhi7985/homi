package com.sbh.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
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
 * Kiểm thử tích hợp Backend M4: Nút "Dùng thử nhanh 1-Click" (`is_demo = true`)
 * và giả lập thanh toán `DEMO_SANDBOX` đi qua tường lửa Demo của PostgreSQL (`chk_ptx_demo_firewall`).
 */
@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class RecruiterDemoIntegrationTests {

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
    void oneClickLandlordDemoAndSandboxPaymentWorkEndToEnd() {
        RestClient client = RestClient.builder().baseUrl("http://localhost:" + port).build();

        // 1. Gọi 1-Click Demo không cần đăng nhập trước
        Map<String, Object> demo = client.post()
                .uri("/api/v1/demo/start-landlord")
                .retrieve()
                .body(Map.class);
        assertThat(demo.get("isDemo")).isEqualTo(true);
        assertThat(demo.get("accessToken")).isNotNull();
        String auth = "Bearer " + demo.get("accessToken");
        String invoiceId = (String) demo.get("pendingInvoiceId");

        // 2. Giả lập thanh toán hóa đơn Demo -> tự động chạy qua DEMO_SANDBOX / DEMO_SIMULATED và PAID
        Map<String, Object> pay = client.post()
                .uri("/api/v1/invoices/" + invoiceId + "/payments")
                .header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 3450000, "transferContent", "Thanh toan gia lap Demo"))
                .retrieve()
                .body(Map.class);
        assertThat(((Map<?, ?>) pay.get("invoice")).get("paymentStatus")).isEqualTo("PAID");
    }
}
