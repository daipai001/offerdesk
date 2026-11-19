package com.offerdesk.module.admin.auth.security;

import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.mapper.AdminUserMapper;
import com.offerdesk.module.admin.audit.service.AdminAuditService;
import com.offerdesk.module.admin.auth.service.AdminSessionService;
import com.offerdesk.common.api.BizException;
import com.offerdesk.common.api.ErrorCode;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 管理端认证与鉴权拦截器：只挂 /admin/**，与用户端的 AuthInterceptor 完全隔离。
 *
 * <p>三道校验缺一不可：
 * <ol>
 *   <li>令牌本身必须是管理端签发的（AdminTokenService 验签 + typ=admin）；</li>
 *   <li>账号当前仍可用 —— 被禁用或删除的管理员，即使令牌没过期也必须立刻失效；</li>
 *   <li>控制器方法声明的权限码必须在当前管理员的权限集合里，缺失返回 403。</li>
 * </ol>
 *
 * <p>被拒绝的请求会往 audit_logs 记一条 result=DENIED 的记录（谁在什么时候
 * 试图访问哪个资源），这是安全审计的基本盘。审计写入失败不能吞掉 403 本身，
 * 因此这里单独 try/catch。
 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final AdminTokenService tokenService;
    private final AdminUserMapper adminUserMapper;
    private final AdminAuditService adminAuditService;
    private final AdminSessionService adminSessionService;

    public AdminAuthInterceptor(AdminTokenService tokenService, AdminUserMapper adminUserMapper,
            AdminAuditService adminAuditService, AdminSessionService adminSessionService) {
        this.tokenService = tokenService;
        this.adminUserMapper = adminUserMapper;
        this.adminAuditService = adminAuditService;
        this.adminSessionService = adminSessionService;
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
        Claims claims = tokenService.parse(token);
        long adminId = Long.parseLong(claims.getSubject());
        // 会话校验：退出登录、禁用账号、重置口令后，已签发的 access 令牌立刻失效
        long sessionId = tokenService.sessionId(claims);
        if (!adminSessionService.active(sessionId)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        AdminUserEntity admin = adminUserMapper.findById(adminId);
        if (admin == null || !"ACTIVE".equals(admin.status)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        // 角色与权限每请求现查：管理员被降权后，旧令牌立即失去高权限能力
        Set<String> permissions = Set.copyOf(adminUserMapper.findPermissionCodes(adminId));
        AdminContext.set(adminId, sessionId, admin.email, adminUserMapper.findRoleCodes(adminId), permissions);
        try {
            enforceMfa(request, handler, admin);
            enforcePermission(request, handler);
        } catch (RuntimeException ex) {
            // preHandle 抛出异常时 Spring 不会回调 afterCompletion，
            // 而线程是复用的：这里不清，下一个请求会带着上一个管理员的身份跑
            AdminContext.clear();
            throw ex;
        }
        return true;
    }

    /** 控制器方法上声明了 @AdminPermission 就强制校验；未声明的接口（如 /admin/me）只要求登录。 */
    /** 高危写操作要求管理员已绑定 MFA；未绑定时仍可登录和访问只读页面去绑定。 */
    private void enforceMfa(HttpServletRequest request, Object handler, AdminUserEntity admin) {
        if (Boolean.TRUE.equals(admin.mfaEnabled) || !(handler instanceof HandlerMethod handlerMethod)) {
            return;
        }
        AdminPermission required = handlerMethod.getMethodAnnotation(AdminPermission.class);
        if (required == null || !AdminPermissions.MFA_REQUIRED.contains(required.value())) {
            return;
        }
        logDenied(request, "MFA_REQUIRED:" + required.value());
        throw new BizException(ErrorCode.FORBIDDEN, "该操作要求先绑定 MFA，请到「账号安全」开启后重试");
    }

    private void enforcePermission(HttpServletRequest request, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return;
        }
        AdminPermission required = handlerMethod.getMethodAnnotation(AdminPermission.class);
        if (required == null || AdminContext.hasPermission(required.value())) {
            return;
        }
        logDenied(request, required.value());
        throw new BizException(ErrorCode.FORBIDDEN, "缺少权限：" + required.value());
    }

    private void logDenied(HttpServletRequest request, String requiredPermission) {
        try {
            adminAuditService.log(null, "PERMISSION_DENIED", "ADMIN", AdminContext.currentAdminId(),
                    "DENIED",
                    Map.of("required", requiredPermission, "path", request.getRequestURI(),
                            "method", request.getMethod()),
                    request.getRemoteAddr());
        } catch (RuntimeException ex) {
            // 审计失败不改变鉴权结果：403 优先，但不能因此把拒绝事件当成成功
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception ex) {
        AdminContext.clear();
    }
}