package com.sbh;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class WalkingSkeletonIntegrationTests {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("sbh_test")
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

    @Test
    void flywayV1MigratesAll43TablesAndReadinessProbeIsUp() {
        Integer tableCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'
                """, Integer.class);
        assertThat(tableCount).isEqualTo(43);

        RestClient client = RestClient.builder().baseUrl("http://localhost:" + port).build();

        ResponseEntity<String> ping = client.get().uri("/api/v1/system/ping").retrieve().toEntity(String.class);
        assertThat(ping.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ping.getBody()).contains("smart-boarding-house").contains("UP");
        assertThat(ping.getHeaders().getFirst("X-Correlation-Id")).isNotBlank();

        ResponseEntity<String> readiness = client.get().uri("/actuator/health/readiness").retrieve().toEntity(String.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readiness.getBody()).contains("UP");
    }

    @Test
    void springModulithBoundariesAreValid() {
        ApplicationModules.of(SmartBoardingHouseApplication.class).verify();
    }
}
