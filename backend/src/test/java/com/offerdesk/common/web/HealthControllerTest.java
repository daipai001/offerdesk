package com.offerdesk.common.web;

import com.offerdesk.common.api.BizException;
import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthControllerTest {

    private DataSource dataSource;
    private Connection connection;
    private StringRedisTemplate redis;
    private RedisConnection redisConnection;
    private HealthController controller;

    @BeforeEach
    void setUp() throws Exception {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);

        redis = mock(StringRedisTemplate.class);
        RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
        redisConnection = mock(RedisConnection.class);
        when(redis.getConnectionFactory()).thenReturn(factory);
        when(factory.getConnection()).thenReturn(redisConnection);
        when(redisConnection.ping()).thenReturn("PONG");

        controller = new HealthController(dataSource, redis);
    }

    @Test
    void livenessDoesNotTouchDependencies() {
        assertDoesNotThrow(() -> controller.health());
    }

    @Test
    void readinessChecksDatabaseAndRedis() {
        assertDoesNotThrow(() -> controller.ready());
    }

    @Test
    void readinessFailsWhenDatabaseIsDown() throws Exception {
        when(connection.isValid(2)).thenReturn(false);
        assertThrows(BizException.class, () -> controller.ready());
    }

    @Test
    void readinessFailsWhenRedisIsDown() {
        when(redisConnection.ping()).thenThrow(new IllegalStateException("redis down"));
        assertThrows(BizException.class, () -> controller.ready());
    }
}
