package com.offerdesk.common.web;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务健康检查。
 *
 * <p>{@code /health} 只做 liveness，供 Docker 判断进程是否存活；
 * {@code /health/ready} 额外检查 MySQL 和 Redis，供负载均衡和发布门禁使用。
 */
@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final DataSource dataSource;
    private final StringRedisTemplate redis;

    public HealthController(DataSource dataSource, StringRedisTemplate redis) {
        this.dataSource = dataSource;
        this.redis = redis;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of("status", "ok", "time", Instant.now().toString()));
    }

    @GetMapping("/health/ready")
    public ApiResponse<Map<String, Object>> ready() {
        checkDatabase();
        checkRedis();
        return ApiResponse.ok(Map.of("status", "ready", "time", Instant.now().toString()));
    }

    private void checkDatabase() {
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(2)) {
                throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "数据库不可用");
            }
        } catch (SQLException ex) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "数据库不可用");
        }
    }

    private void checkRedis() {
        RedisConnection connection = redis.getConnectionFactory().getConnection();
        try {
            if (!"PONG".equalsIgnoreCase(connection.ping())) {
                throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "Redis 不可用");
            }
        } catch (RuntimeException ex) {
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "Redis 不可用");
        } finally {
            connection.close();
        }
    }
}
