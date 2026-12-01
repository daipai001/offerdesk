package com.offerdesk.integration;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * schema + 迁移 + purge_user 存储过程的真实 MySQL 集成测试。
 *
 * <p>不启动 Spring 容器，避免把测试变成脆弱的全链路测试；这里专门验证
 * 「数据库底座能初始化、注销清理确实物理删除业务数据、删除工单保留脱敏记录」。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class PurgeUserProcedureIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("offerdesk")
            .withUsername("offerdesk")
            .withPassword("offerdesk-test")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("..", "docs").toAbsolutePath()),
                    "/schema")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("..", "deploy", "init-db.sh")
                    .toAbsolutePath()), "/init-db.sh");

    @Test
    void purgeUserPhysicallyDeletesBusinessRowsAndKeepsMaskedTicket() throws Exception {
        String rootPassword = MYSQL.getPassword();
        var init = MYSQL.execInContainer("bash", "-c",
                "MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_ROOT_USER=root "
                        + "MYSQL_ROOT_PASSWORD='" + rootPassword + "' MYSQL_DATABASE=offerdesk "
                        + "SCHEMA_DIR=/schema SEED_CAREER=false bash /init-db.sh");
        assertEquals(0, init.getExitCode(), init.getStderr());

        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), "root", rootPassword)) {
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            long userId;
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO users (openid, nickname, status, purge_at) VALUES (?, ?, 'PENDING_DELETE', ?)",
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, "integration_purge_user");
                statement.setString(2, "待清理用户");
                statement.setObject(3, now.minusMinutes(1));
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    assertTrue(keys.next());
                    userId = keys.getLong(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO jobs (user_id, title, parse_status, decision) VALUES (?, '测试岗位', 'PARSED', 'STASHED')",
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, userId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO deletion_requests (user_id, status, previous_user_status, purge_at, created_at) "
                            + "VALUES (?, 'PURGE_QUEUED', 'ACTIVE', ?, ?)")) {
                statement.setLong(1, userId);
                statement.setObject(2, now.minusMinutes(1));
                statement.setObject(3, now.minusDays(8));
                statement.executeUpdate();
            }

            try (PreparedStatement statement = connection.prepareStatement("CALL purge_user(?)")) {
                statement.setLong(1, userId);
                statement.execute();
            }

            assertRowCount(connection, "SELECT COUNT(*) FROM users WHERE id = " + userId, 0);
            assertRowCount(connection, "SELECT COUNT(*) FROM jobs WHERE user_id = " + userId, 0);
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT status, user_id, previous_user_status FROM deletion_requests "
                            + "WHERE previous_user_status = 'ACTIVE' ORDER BY id DESC LIMIT 1");
                    ResultSet result = statement.executeQuery()) {
                assertTrue(result.next());
                assertEquals("PURGED", result.getString("status"));
                assertEquals(null, result.getObject("user_id"));
            }
        }
    }

    private static void assertRowCount(Connection connection, String sql, long expected) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            assertTrue(result.next());
            assertEquals(expected, result.getLong(1));
        }
    }
}
