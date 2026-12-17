package com.offerdesk.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.ratelimit.RateLimitService;
import com.offerdesk.common.web.HealthController;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.admin.auth.domain.vo.AdminCaptchaVO;
import com.offerdesk.module.admin.auth.service.impl.AdminCaptchaServiceImpl;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.UserMapper;
import com.offerdesk.module.user.auth.security.TokenStore;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemCreateRequest;
import com.offerdesk.module.user.resume.domain.dto.ResumeItemUpdateRequest;
import com.offerdesk.module.user.resume.domain.entity.ResumeEntity;
import com.offerdesk.module.user.resume.domain.vo.ResumeItemMutationResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeResponse;
import com.offerdesk.module.user.resume.domain.vo.ResumeVersionVO;
import com.offerdesk.module.user.resume.mapper.ResumeMapper;
import com.offerdesk.module.user.resume.service.impl.ResumeServiceImpl;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.sql.DataSource;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * 真实 MySQL 8.4 + Redis 集成测试。
 *
 * <p>MySQL 使用 docs/ 下的完整 schema 与 deploy/init-db.sh 跑完全部迁移，
 * 再通过真实 MyBatis Mapper 验证简历 / 条目 / 版本链路；Redis 使用真实
 * Redis 7 容器验证限流 Lua 脚本、refresh token 存储、管理端验证码与 readiness。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class OfferDeskMySqlRedisIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("offerdesk")
            .withUsername("offerdesk")
            .withPassword("offerdesk-test")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("..", "docs").toAbsolutePath()),
                    "/schema")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("..", "deploy", "init-db.sh")
                    .toAbsolutePath()), "/init-db.sh");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    private static volatile boolean schemaInitialized;

    @Test
    void resumeLifecyclePersistsThroughRealMyBatisMappers() throws Exception {
        ensureSchemaInitialized();
        DataSource dataSource = newDataSource();
        SqlSessionFactory factory = newSqlSessionFactory(dataSource);

        try (SqlSession session = factory.openSession(true)) {
            UserMapper userMapper = session.getMapper(UserMapper.class);
            ResumeMapper resumeMapper = session.getMapper(ResumeMapper.class);

            UserEntity user = new UserEntity();
            user.openid = "it-" + UUID.randomUUID();
            user.nickname = "集成测试用户";
            user.status = "ACTIVE";
            user.agreementVersion = "v1";
            user.aiConsent = true;
            assertEquals(1, userMapper.insert(user));
            assertNotNull(user.id);
            assertNotNull(userMapper.lockById(user.id));

            RequestContext.setUserId(user.id);
            try {
                ResumeServiceImpl service = new ResumeServiceImpl(resumeMapper, userMapper,
                        new ObjectMapper());

                ResumeEntity current = service.currentResume(user.id);
                assertNotNull(current);
                assertEquals("我的简历", current.name);

                ResumeResponse empty = service.overview();
                assertNull(empty.version());
                assertTrue(empty.items().isEmpty());
                assertEquals(1, empty.resumes().size());
                assertEquals(3, empty.resumeLimit());

                ResumeItemMutationResponse created = service.create(new ResumeItemCreateRequest(
                        " project ", " 项目 ", " 内容 ", " 指标 ", List.of(" Java ", "JAVA")));
                assertEquals("PROJECT", created.category());
                assertEquals("项目", created.title());
                assertEquals(List.of("Java"), created.skillTags());
                assertEquals(List.of("Java"), created.rawTags());
                assertEquals(1, created.version());
                String versionOneId = created.snapshotId();
                assertNotNull(versionOneId);
                assertEquals(1, count(dataSource,
                        "SELECT COUNT(*) FROM resume_items WHERE user_id = ? AND deleted_at IS NULL",
                        user.id));
                assertEquals(1, count(dataSource,
                        "SELECT COUNT(*) FROM resume_versions WHERE user_id = ?", user.id));

                ResumeItemMutationResponse updated = service.update(Long.parseLong(created.id()),
                        new ResumeItemUpdateRequest(" skill ", " 新标题 ", " 新内容 ", " 新指标 ",
                                List.of(" MySQL "), created.version()));
                assertEquals("SKILL", updated.category());
                assertEquals("新标题", updated.title());
                assertEquals("新内容", updated.content());
                assertEquals(2, updated.version());
                assertEquals(List.of("MySQL"), updated.skillTags());

                ResumeVersionVO versionTwo = service.createVersion();
                assertEquals("v2", versionTwo.name());
                assertTrue(versionTwo.isDefault());
                assertEquals(1, versionTwo.itemCount());
                assertEquals(2, count(dataSource,
                        "SELECT COUNT(*) FROM resume_versions WHERE user_id = ?", user.id));

                ResumeVersionVO switched = service.switchVersion(Long.parseLong(versionOneId));
                assertEquals("v1", switched.name());
                assertTrue(switched.isDefault());
                assertEquals(1, switched.itemCount());
                assertEquals("v1", queryString(dataSource,
                        "SELECT name FROM resume_versions WHERE user_id = ? "
                                + "AND is_default = 1 AND archived_at IS NULL",
                        user.id));
                assertEquals(1, count(dataSource,
                        "SELECT COUNT(*) FROM resume_items WHERE user_id = ? AND deleted_at IS NULL",
                        user.id));
                assertEquals("新标题", queryString(dataSource,
                        "SELECT title FROM resume_items WHERE user_id = ? AND deleted_at IS NULL",
                        user.id));

                ResumeResponse restored = service.overview();
                assertEquals(versionOneId, restored.version().id());
                assertEquals(1, restored.items().size());
                assertEquals("新标题", restored.items().get(0).title());
                assertEquals(List.of("MySQL"), restored.items().get(0).skillTags());
            } finally {
                RequestContext.clear();
            }
        }
    }

    @Test
    void redisServicesUseRealRedisForRateLimitTokensCaptchaAndReadiness() throws Exception {
        ensureSchemaInitialized();
        DataSource dataSource = newDataSource();
        LettuceConnectionFactory connectionFactory = new LettuceConnectionFactory(
                REDIS.getHost(), REDIS.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        StringRedisTemplate redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        try {
            String limitKey = "it-" + UUID.randomUUID();
            RateLimitService rateLimitService = new RateLimitService(redis);
            rateLimitService.check(limitKey, 2, Duration.ofMinutes(5));
            rateLimitService.check(limitKey, 2, Duration.ofMinutes(5));
            BizException limited = assertThrows(BizException.class,
                    () -> rateLimitService.check(limitKey, 2, Duration.ofMinutes(5)));
            assertEquals(ErrorCode.RATE_LIMITED, limited.errorCode());
            Set<String> rateKeys = redis.keys("rate:" + limitKey + ":*");
            assertNotNull(rateKeys);
            assertEquals(1, rateKeys.size());
            assertTrue(redis.getExpire(rateKeys.iterator().next()) > 0);

            long limitedUser = 900_000L + ThreadLocalRandom.current().nextInt(100_000);
            rateLimitService.checkUserStrict("export", limitedUser, 1, Duration.ofMinutes(5));
            BizException userLimited = assertThrows(BizException.class,
                    () -> rateLimitService.checkUserStrict("export", limitedUser, 1,
                            Duration.ofMinutes(5)));
            assertEquals(ErrorCode.RATE_LIMITED, userLimited.errorCode());

            TokenStore tokenStore = new TokenStore(redis);
            String jti = "it-jti-" + UUID.randomUUID();
            tokenStore.saveRefresh(jti, 42L, 60);
            assertEquals("42", redis.opsForValue().get("auth:refresh:" + jti));
            assertTrue(tokenStore.consumeRefresh(jti));
            assertFalse(tokenStore.consumeRefresh(jti));

            long tokenUser = 1_000_000L + ThreadLocalRandom.current().nextInt(100_000);
            long otherUser = tokenUser + 1;
            String first = "it-revoke-a-" + UUID.randomUUID();
            String second = "it-revoke-b-" + UUID.randomUUID();
            String other = "it-revoke-c-" + UUID.randomUUID();
            tokenStore.saveRefresh(first, tokenUser, 60);
            tokenStore.saveRefresh(second, tokenUser, 60);
            tokenStore.saveRefresh(other, otherUser, 60);
            assertEquals(2, tokenStore.revokeAllForUser(tokenUser));
            assertFalse(redis.hasKey("auth:refresh:" + first));
            assertFalse(redis.hasKey("auth:refresh:" + second));
            assertTrue(redis.hasKey("auth:refresh:" + other));
            tokenStore.revoke(other);
            assertFalse(tokenStore.consumeRefresh(other));

            AdminCaptchaServiceImpl captchaService = new AdminCaptchaServiceImpl(redis, true);
            AdminCaptchaVO firstCaptcha = captchaService.issue();
            assertNotNull(firstCaptcha.captchaId());
            assertTrue(firstCaptcha.image().startsWith("data:image/png;base64,"));
            assertNotNull(firstCaptcha.debugCode());
            assertEquals(4, firstCaptcha.debugCode().length());
            assertFalse(captchaService.verify(firstCaptcha.captchaId(), "ZZZZ"));
            assertFalse(captchaService.verify(firstCaptcha.captchaId(), firstCaptcha.debugCode()));

            AdminCaptchaVO secondCaptcha = captchaService.issue();
            assertTrue(captchaService.verify(secondCaptcha.captchaId(),
                    secondCaptcha.debugCode().toLowerCase(Locale.ROOT)));
            assertFalse(captchaService.verify(secondCaptcha.captchaId(),
                    secondCaptcha.debugCode()));
            assertFalse(captchaService.verify(null, "ABCD"));
            assertFalse(captchaService.verify(secondCaptcha.captchaId(), " "));

            HealthController healthController = new HealthController(dataSource, redis);
            ApiResponse<Map<String, Object>> ready = healthController.ready();
            assertEquals(0, ready.code());
            assertEquals("ready", ready.data().get("status"));
        } finally {
            connectionFactory.destroy();
        }
    }

    private static synchronized void ensureSchemaInitialized() throws Exception {
        if (schemaInitialized) {
            return;
        }
        String rootPassword = MYSQL.getPassword();
        var init = MYSQL.execInContainer("bash", "-c",
                "MYSQL_HOST=127.0.0.1 MYSQL_PORT=3306 MYSQL_ROOT_USER=root "
                        + "MYSQL_ROOT_PASSWORD='" + rootPassword + "' MYSQL_DATABASE=offerdesk "
                        + "SCHEMA_DIR=/schema SEED_CAREER=false bash /init-db.sh");
        assertEquals(0, init.getExitCode(), init.getStderr());
        schemaInitialized = true;
    }

    private static DataSource newDataSource() {
        UnpooledDataSource dataSource = new UnpooledDataSource();
        dataSource.setDriver("com.mysql.cj.jdbc.Driver");
        dataSource.setUrl(MYSQL.getJdbcUrl());
        dataSource.setUsername("root");
        dataSource.setPassword(MYSQL.getPassword());
        return dataSource;
    }

    private static SqlSessionFactory newSqlSessionFactory(DataSource dataSource) {
        Environment environment = new Environment("integration", new JdbcTransactionFactory(),
                dataSource);
        Configuration configuration = new Configuration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(ResumeMapper.class);
        configuration.addMapper(UserMapper.class);
        return new SqlSessionFactoryBuilder().build(configuration);
    }

    private static long count(DataSource dataSource, String sql, long userId) throws Exception {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next());
                return result.getLong(1);
            }
        }
    }

    private static String queryString(DataSource dataSource, String sql, long userId)
            throws Exception {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                assertTrue(result.next());
                return result.getString(1);
            }
        }
    }
}
