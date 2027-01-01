package com.sbh.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
import java.time.OffsetDateTime;
import java.util.List;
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
 * Kiểm thử tích hợp Backend M3:
 * - Tính tiền phòng theo số ngày thực tế trong tháng (3tr / 31 * 15 = 1,451,613) + điện/nước -> ISSUED + VietQR ref.
 * - Thanh toán nhiều đợt (PARTIALLY_PAID) & Chuyển dư tự động cộng vào Ví tiền thừa người thuê (CreditLedger).
 * - Khiếu nại hóa đơn đã PAID + Phát hành CREDIT_NOTE (giữ nguyên hóa đơn gốc, cộng tiền hoàn vào ví) & DEBIT_NOTE độc lập.
 */
@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class BillingPaymentAndDisputeIntegrationTests {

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
    void fullBillingPartialPaymentOverpaymentCreditNoteAndDebitNoteFlow() {
        RestClient client = RestClient.builder().baseUrl("http://localhost:" + port).build();
        Map<String, Object> reg = client.post().uri("/api/v1/auth/register/landlord")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("loginIdentifier", "m3-owner@example.com", "password", "Password123!", "displayName", "Chu Tro M3", "contactPhone", "0909000333"))
                .retrieve().body(Map.class);
        String auth = "Bearer " + reg.get("accessToken");

        String bhId = (String) client.post().uri("/api/v1/boarding-houses")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "NT-M3", "name", "Nha Tro M3", "addressLine", "Da Nang"))
                .retrieve().body(Map.class).get("id");

        String roomId = (String) client.post().uri("/api/v1/boarding-houses/" + bhId + "/rooms")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("code", "P301", "floorLabel", "T3", "baseMonthlyRent", 3000000, "maxOccupants", 2))
                .retrieve().body(Map.class).get("id");

        String taId = (String) client.post().uri("/api/v1/tenants")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("fullName", "Tran Thi B", "phone", "0988777666"))
                .retrieve().body(Map.class).get("tenantAccountId");

        String contractId = (String) client.post().uri("/api/v1/contracts")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "roomId", roomId, "tenantAccountId", taId,
                        "startDate", "2026-07-01", "endDate", "2027-06-30",
                        "agreedMonthlyRent", 3000000, "agreedDepositAmount", 3000000))
                .retrieve().body(Map.class).get("id");

        client.post().uri("/api/v1/contracts/" + contractId + "/activate")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("moveInAt", OffsetDateTime.now().minusDays(2).toString()))
                .retrieve().body(Map.class);

        // 1. Phát hành hóa đơn nửa tháng 7 (31 ngày, ở 15 ngày -> 1,451,613 + 548,387 điện nước = 2,000,000)
        Map<String, Object> inv = client.post().uri("/api/v1/invoices/issue-monthly")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "contractId", contractId,
                        "billingPeriod", "2026-07-01",
                        "periodStart", "2026-07-17",
                        "periodEnd", "2026-07-31",
                        "monthlyRent", 3000000,
                        "utilityTotal", 548387))
                .retrieve().body(Map.class);
        assertThat(inv.get("invoiceStatus")).isEqualTo("ISSUED");
        assertThat(inv.get("paymentStatus")).isEqualTo("UNPAID");
        assertThat(((Number) inv.get("originalGrossTotal")).longValue()).isEqualTo(2000000L);
        assertThat((String) inv.get("vietqrReference")).startsWith("SBH");
        String invoiceId = (String) inv.get("id");

        // 2. Thanh toán đợt 1: 1,000,000 -> PARTIALLY_PAID
        Map<String, Object> pay1 = client.post().uri("/api/v1/invoices/" + invoiceId + "/payments")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 1000000, "transferContent", "Dong dot 1"))
                .retrieve().body(Map.class);
        assertThat(((Map<?, ?>) pay1.get("invoice")).get("paymentStatus")).isEqualTo("PARTIALLY_PAID");

        // 3. Thanh toán đợt 2: 1,500,000 -> Hóa đơn PAID, dư 500,000 tự động vào CreditLedger!
        Map<String, Object> pay2 = client.post().uri("/api/v1/invoices/" + invoiceId + "/payments")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 1500000, "transferContent", "Dong dot 2 chuyen du"))
                .retrieve().body(Map.class);
        assertThat(((Map<?, ?>) pay2.get("invoice")).get("paymentStatus")).isEqualTo("PAID");
        assertThat(((Number) ((Map<?, ?>) pay2.get("overpaymentCredit")).get("signedAmount")).longValue()).isEqualTo(500000L);

        // 4. Khiếu nại hóa đơn đã PAID & Phát hành CREDIT_NOTE 200,000 -> Ví tiền thừa tăng lên 700,000!
        Map<String, Object> dispute = client.post().uri("/api/v1/invoices/" + invoiceId + "/disputes")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("isLateRequest", false, "disputedComponent", "WATER", "tenantReason", "Sai so nuoc"))
                .retrieve().body(Map.class);
        assertThat(dispute.get("status")).isEqualTo("OPEN");

        Map<String, Object> cn = client.post().uri("/api/v1/invoices/" + invoiceId + "/credit-notes")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 200000, "reason", "Hoan chenh lech tien nuoc"))
                .retrieve().body(Map.class);
        assertThat(cn.get("adjustmentType")).isEqualTo("CREDIT_NOTE");

        // 5. Phát hành DEBIT_NOTE độc lập 300,000 (trạng thái UNPAID, không làm bẩn hóa đơn gốc)
        Map<String, Object> dn = client.post().uri("/api/v1/invoices/" + invoiceId + "/debit-notes")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", 300000, "reason", "Thu bo sung phi gui xe"))
                .retrieve().body(Map.class);
        assertThat(dn.get("adjustmentType")).isEqualTo("DEBIT_NOTE");
        assertThat(dn.get("debitPaymentStatus")).isEqualTo("UNPAID");

        // 6. Kiểm tra sổ cái ví tiền thừa có 2 dòng (+500k chuyển dư, +200k Credit Note -> số dư 700k)
        List<Map<String, Object>> ledger = client.get()
                .uri("/api/v1/tenant-accounts/" + taId + "/credit-ledger")
                .header(HttpHeaders.AUTHORIZATION, auth)
                .retrieve().body(List.class);
        assertThat(ledger).hasSize(2);
        assertThat(((Number) ledger.get(1).get("balanceAfter")).longValue()).isEqualTo(700000L);
    }
}
