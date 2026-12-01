package com.offerdesk.module.user.auth.security;

import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import com.offerdesk.common.web.RequestContext;
import com.offerdesk.module.user.account.domain.entity.DeletionRequestEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import com.offerdesk.module.user.account.mapper.DeletionMapper;
import com.offerdesk.module.user.account.mapper.UserMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 认证拦截器：校验 Authorization: Bearer {access_token}，
 * 把 JWT 中的 user_id 写入 RequestContext，业务层只从上下文取用户身份。
 * 立即注销后用户行已删除，旧 access_token 即使未过期也必须被拒绝。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern EXPORT_ITEM_PATH = Pattern.compile("^/api/v1/exports/\\d+(/download)?$");
    private static final Set<String> COOLING_GET_PATHS = Set.of(
            "/api/v1/me", "/api/v1/me/deletion", "/api/v1/me/reminder-settings",
            "/api/v1/notifications/config", "/api/v1/exports");
    private static final Set<String> COOLING_POST_PATHS = Set.of(
            "/api/v1/me/deletion/cancel", "/api/v1/exports");

    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final DeletionMapper deletionMapper;

    public AuthInterceptor(JwtService jwtService, UserMapper userMapper, DeletionMapper deletionMapper) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.deletionMapper = deletionMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        Claims claims = jwtService.parseAccessToken(token);
        long userId = Long.parseLong(claims.getSubject());
        UserEntity user = userMapper.findById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (!"ACTIVE".equals(user.status)) {
            // 管理端创建的 7 天冷静期工单允许用户查看状态、撤销和导出；
            // 其它 PENDING_DELETE / DISABLED 请求仍然拒绝，避免注销流程中继续写业务数据。
            if (!"PENDING_DELETE".equals(user.status)
                    || !coolingRequestAllowed(request)
                    || !hasCoolingDeletion(userId)) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
        }
        RequestContext.setUserId(userId);
        return true;
    }

    private boolean coolingRequestAllowed(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        if ("GET".equalsIgnoreCase(method)) {
            return COOLING_GET_PATHS.contains(uri) || EXPORT_ITEM_PATH.matcher(uri).matches();
        }
        if ("POST".equalsIgnoreCase(method)) {
            return COOLING_POST_PATHS.contains(uri);
        }
        return false;
    }

    private boolean hasCoolingDeletion(long userId) {
        DeletionRequestEntity latest = deletionMapper.findLatest(userId);
        return latest != null && "COOLING".equals(latest.status);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception ex) {
        RequestContext.clearUser();
    }
}
