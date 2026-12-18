package com.offerdesk.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.web.HealthController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Full Spring Boot 4 context smoke against real MySQL 8.4 and Redis 7.
 *
 * <p>Starts the real application context (no web port) with production-default
 * safety flags and verifies readiness, Jackson 2 configuration, and the
 * Boot 4 modular auto-configurations (RestClient, MyBatis, DataSource, Redis).</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class OfferDeskApplicationContextIntegrationTest {

    private static final Path DATA_DIR = createTempDir();

    @Container
    static final InitializedMySqlContainer MYSQL = new InitializedMySqlContainer();

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("offerdesk.jwt.secret", () -> "context-test-user-jwt-secret-0123456789");
        registry.add("offerdesk.admin.jwt.secret", () -> "context-test-admin-jwt-secret-9876543210");
        registry.add("offerdesk.storage.type", () -> "local");
        registry.add("offerdesk.storage.avatar-dir", () -> DATA_DIR.resolve("avatars").toString());
        registry.add("offerdesk.storage.export-dir", () -> DATA_DIR.resolve("exports").toString());
        registry.add("offerdesk.storage.resume-dir", () -> DATA_DIR.resolve("resumes").toString());
        registry.add("offerdesk.backup.dir", () -> DATA_DIR.resolve("backups").toString());
        registry.add("offerdesk.backup.enabled", () -> "false");
        registry.add("offerdesk.ai.enabled", () -> "false");
        registry.add("offerdesk.wechat.subscribe.enabled", () -> "false");
        registry.add("offerdesk.reminders.cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.purge.cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.retention.cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.backup.cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.storage.cleanup-cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.wechat.subscribe.cron", () -> "0 0 0 1 1 *");
        registry.add("offerdesk.parse.retry-delay-ms", () -> "3600000");
    }

    @Autowired
    private Environment environment;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private HealthController healthController;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void contextStartsWithProductionSafeDefaultsAndRealInfrastructure() throws Exception {
        assertEquals("false", environment.getProperty("offerdesk.wechat.mock-login"));
        assertEquals("false", environment.getProperty("offerdesk.admin.captcha.debug-code"));
        assertEquals("false", environment.getProperty("springdoc.api-docs.enabled"));
        assertEquals("false", environment.getProperty("offerdesk.backup.offsite.enabled"));
        assertEquals("jackson2", environment.getProperty("spring.http.converters.preferred-json-mapper"));
        assertEquals("SNAKE_CASE", environment.getProperty("spring.jackson2.property-naming-strategy"));
        assertEquals("non_null", environment.getProperty("spring.jackson2.default-property-inclusion"));

        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.isValid(2));
        }
        try (RedisConnection connection = redisTemplate.getConnectionFactory().getConnection()) {
            assertEquals("PONG", connection.ping());
        }

        ApiResponse<Map<String, Object>> health = healthController.health();
        assertEquals(0, health.code());
        assertEquals("ok", health.data().get("status"));
        ApiResponse<Map<String, Object>> ready = healthController.ready();
        assertEquals(0, ready.code());
        assertEquals("ready", ready.data().get("status"));

        record Sample(String firstName, String optional) {
        }
        assertEquals("{\"first_name\":\"a\"}", objectMapper.writeValueAsString(new Sample("a", null)));
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("offerdesk-context-it-");
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static final class InitializedMySqlContainer extends MySQLContainer<InitializedMySqlContainer> {

        InitializedMySqlContainer() {
            super("mysql:8.4");
            withDatabaseName("offerdesk")
                    .withUsername("offerdesk")
                    .withPassword("offerdesk-test")
                    .withCopyFileToContainer(MountableFile.forHostPath(
                            Path.of("..", "docs").toAbsolutePath()), "/schema")
                    .withCopyFileToContainer(MountableFile.forHostPath(
                            Path.of("..", "deploy", "init-db.sh").toAbsolutePath()), "/init-db.sh");
        }

        @Override
        protected void containerIsStarted(InspectContainerResponse containerInfo) {
            super.containerIsStarted(containerInfo);
            try {
                var init = execInContainer("bash", "-c",
                        "MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_ROOT_USER=root "
                                + "MYSQL_ROOT_PASSWORD='" + getPassword() + "' MYSQL_DATABASE=offerdesk "
                                + "SCHEMA_DIR=/schema SEED_CAREER=false bash /init-db.sh");
                if (init.getExitCode() != 0) {
                    throw new IllegalStateException("init-db failed: " + init.getStderr());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("init-db interrupted", ex);
            } catch (Exception ex) {
                throw new IllegalStateException("init-db failed", ex);
            }
        }
    }
}
