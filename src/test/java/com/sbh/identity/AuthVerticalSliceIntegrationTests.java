package com.sbh.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbh.SmartBoardingHouseApplication;
import java.net.HttpCookie;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(classes = SmartBoardingHouseApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuthVerticalSliceIntegrationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("sbh_auth_test")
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
    @Autowired JdbcTemplate jdbc;

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    private String extractRefreshCookieValue(ResponseEntity<?> response) {
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(cookies).isNotNull().isNotEmpty();
        return cookies.stream()
                .flatMap(h -> HttpCookie.parse(h).stream())
                .filter(c -> AuthController.REFRESH_COOKIE_NAME.equals(c.getName()))
                .map(HttpCookie::getValue)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void fullLandlordAuthLifecycleWithRotationReuseDetectionAndLockout() {
        RestClient rc = client();

        // 1. Register Landlord -> atomically creates BOTH `users` and `landlords`
        ResponseEntity<Map> regResp = rc.post()
                .uri("/api/v1/auth/register/landlord")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "loginIdentifier", "ChuTro.MinhTam@example.com",
                        "password", "StrongPass!123",
                        "displayName", "Nha tro Minh Tam",
                        "contactPhone", "0905123456"))
                .retrieve()
                .toEntity(Map.class);
        assertThat(regResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String accessToken1 = (String) regResp.getBody().get("accessToken");
        String refreshToken1 = extractRefreshCookieValue(regResp);

        // Verify refresh token is NOT stored in plaintext (64-char SHA-256 hex only)
        Integer rawMatches = jdbc.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_sha256 = ?", Integer.class, refreshToken1);
        assertThat(rawMatches).isZero();
        Integer landlordCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM landlords WHERE display_name = 'Nha tro Minh Tam'", Integer.class);
        assertThat(landlordCount).isEqualTo(1);

        // 2. Duplicate registration (case-insensitive) -> 409 Conflict
        try {
            rc.post()
                    .uri("/api/v1/auth/register/landlord")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "loginIdentifier", "chutro.minhtam@example.com",
                            "password", "AnotherPass!123",
                            "displayName", "Dup",
                            "contactPhone", "0905000000"))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 409 Conflict for duplicate email");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        }

        // 3. Unauthenticated /me -> 401; Authenticated /me -> 200
        try {
            rc.get().uri("/api/v1/auth/me").retrieve().toBodilessEntity();
            throw new AssertionError("Expected 401 for unauthenticated /me");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        ResponseEntity<Map> meResp = rc.get()
                .uri("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken1)
                .retrieve()
                .toEntity(Map.class);
        assertThat(meResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meResp.getBody().get("role")).isEqualTo("LANDLORD");

        // 4. Refresh rotation issues refreshToken2
        ResponseEntity<Map> refreshResp = rc.post()
                .uri("/api/v1/auth/refresh")
                .header(HttpHeaders.COOKIE, AuthController.REFRESH_COOKIE_NAME + "=" + refreshToken1)
                .retrieve()
                .toEntity(Map.class);
        assertThat(refreshResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        String refreshToken2 = extractRefreshCookieValue(refreshResp);
        assertThat(refreshToken2).isNotEqualTo(refreshToken1);

        // 5. REUSE DETECTION (ARCH-10): replaying old refreshToken1 revokes ENTIRE family!
        try {
            rc.post()
                    .uri("/api/v1/auth/refresh")
                    .header(HttpHeaders.COOKIE, AuthController.REFRESH_COOKIE_NAME + "=" + refreshToken1)
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 401 on refresh token reuse");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        // Confirm even the legitimate newer refreshToken2 is now rejected because the family was revoked
        try {
            rc.post()
                    .uri("/api/v1/auth/refresh")
                    .header(HttpHeaders.COOKIE, AuthController.REFRESH_COOKIE_NAME + "=" + refreshToken2)
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 401 after family revocation");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        String familyStatus = jdbc.queryForObject(
                "SELECT family_status FROM refresh_token_families LIMIT 1", String.class);
        assertThat(familyStatus).isEqualTo("REVOKED_REUSE_DETECTED");

        // 6. Brute-force lockout: 5 wrong passwords lock account -> 6th attempt returns 423 LOCKED
        for (int i = 0; i < 5; i++) {
            try {
                rc.post()
                        .uri("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("loginIdentifier", "chutro.minhtam@example.com", "password", "WrongPassword1"))
                        .retrieve()
                        .toBodilessEntity();
                throw new AssertionError("Expected 401 on wrong password");
            } catch (HttpClientErrorException ex) {
                assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            }
        }
        try {
            rc.post()
                    .uri("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("loginIdentifier", "chutro.minhtam@example.com", "password", "StrongPass!123"))
                    .retrieve()
                    .toBodilessEntity();
            throw new AssertionError("Expected 423 Locked after 5 failed attempts");
        } catch (HttpClientErrorException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.LOCKED);
        }
    }
}
