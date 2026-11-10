package com.offerdesk.module.admin.audit.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import com.offerdesk.module.admin.settings.service.RetentionScheduler;

/**
 * 管理端审计写入。
 *
 * <p>审计是只追加的账本：业务代码不允许修改或删除审计行，唯一的删除入口是
 * 保留策略清理任务（{@link #deleteOlderThan}），按 created_at 分批物理删除过期记录。
 * meta 只允许放资源 ID、计数、错误类型和脱敏摘要，禁止塞简历/JD/模型请求原文。
 */
@Mapper
public interface AdminAuditMapper {

    @Insert("INSERT INTO audit_logs (user_id, admin_id, admin_role, actor_type, action, resource_type, "
            + "resource_id, request_id, ip, result, meta) "
            + "VALUES (#{userId}, #{adminId}, #{adminRole}, 'ADMIN', #{action}, #{resourceType}, "
            + "#{resourceId}, #{requestId}, #{ip}, #{result}, #{meta})")
    int insert(@Param("userId") Long userId,
            @Param("adminId") Long adminId,
            @Param("adminRole") String adminRole,
            @Param("action") String action,
            @Param("resourceType") String resourceType,
            @Param("resourceId") Long resourceId,
            @Param("requestId") String requestId,
            @Param("ip") String ip,
            @Param("result") String result,
            @Param("meta") String meta);

    /**
     * 保留策略清理：删除创建时间早于阈值的审计行，单次最多 limit 行（分批执行，避免长事务）。
     *
     * <p>只允许 RetentionScheduler 调用；清理本身不写审计，避免「清理审计」把审计表越清越多。
     */
    @Delete("DELETE FROM audit_logs WHERE created_at < #{before} LIMIT #{limit}")
    int deleteOlderThan(@Param("before") LocalDateTime before, @Param("limit") int limit);
}