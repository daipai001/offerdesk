package com.offerdesk.module.admin.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerdesk.module.admin.audit.mapper.AdminAuditMapper;
import com.offerdesk.module.admin.auth.security.AdminContext;
import com.offerdesk.common.web.RequestContext;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.offerdesk.module.admin.auth.service.AdminAuthService;

/**
 * 管理端审计写入的统一入口。
 *
 * <p>三条约定：
 * <ol>
 *   <li>操作者信息只从 AdminContext / RequestContext 取，接口参数里没有 admin_id 可伪造；</li>
 *   <li>调用方若在事务里，审计与业务同生共死 —— 审计写不进去，业务改动也不允许落地；</li>
 *   <li>meta 由调用方传入 Map，这里统一序列化，避免各处手拼 JSON 出错。</li>
 * </ol>
 */
@Service
public class AdminAuditService {

    private final AdminAuditMapper adminAuditMapper;
    private final ObjectMapper objectMapper;

    public AdminAuditService(AdminAuditMapper adminAuditMapper, ObjectMapper objectMapper) {
        this.adminAuditMapper = adminAuditMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 记录一次管理员动作。
     *
     * @param userId       动作针对的用户；与用户无关的管理动作传 null
     * @param resourceType 资源类型，例如 USER / EXPORT / ADMIN
     * @param resourceId   资源 ID；没有具体资源时传 null
     * @param result       SUCCESS / DENIED / FAILED
     * @param meta         脱敏摘要（资源 ID、计数、错误类型），可为 null
     * @param ip           来源地址
     */
    public void log(Long userId, String action, String resourceType, Long resourceId,
            String result, Map<String, Object> meta, String ip) {
        write(AdminContext.currentAdminId(), primaryRole(), userId, action, resourceType, resourceId,
                result, meta, ip);
    }

    /**
     * 认证链路专用：登录成功/失败时还没有 AdminContext，操作者必须由调用方显式传入。
     *
     * <p>只允许 AdminAuthService 调用 —— 操作者仍然不能从接口参数里取，
     * 否则「谁登录失败了」就可以被伪造。登录成功后会话已建立时，角色仍取当前上下文。
     */
    public void logAuth(Long actorAdminId, Long userId, String action, String resourceType,
            Long resourceId, String result, Map<String, Object> meta, String ip) {
        write(actorAdminId, primaryRole(), userId, action, resourceType, resourceId, result, meta, ip);
    }

    private void write(Long adminId, String adminRole, Long userId, String action,
            String resourceType, Long resourceId, String result, Map<String, Object> meta, String ip) {
        String metaJson;
        try {
            metaJson = meta == null ? null : objectMapper.writeValueAsString(meta);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("审计 meta 序列化失败", ex);
        }
        adminAuditMapper.insert(userId, adminId, adminRole, action, resourceType, resourceId,
                RequestContext.currentRequestId(), ip, result, metaJson);
    }

    /** admin_role 列是单值 VARCHAR(32)，取角色列表的第一项即可满足审计检索需要。 */
    private String primaryRole() {
        List<String> roles = AdminContext.currentRoles();
        return roles.isEmpty() ? null : roles.get(0);
    }
}