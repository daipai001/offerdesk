package com.offerdesk.module.admin.users.mapper;

import com.offerdesk.module.admin.audit.domain.entity.AuditLogEntity;
import com.offerdesk.module.admin.users.domain.entity.UserRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理端「用户目录」查询。
 *
 * <p>与用户端 UserMapper 的分工：那边服务小程序本人（按 openid 找、按 id 锁行），
 * 这边服务运营检索（多条件筛选 + 游标分页 + 计数），共用同一张 users 表。
 * 领取字段里没有简历、JD 与模型原文 —— 管理端不出这些内容。
 */
@Mapper
public interface AdminUsersMapper {

    /** 列表与详情共用的列：两个计数子查询 + 微信授权状态。 */
    String COLUMNS = "u.id, u.nickname, u.openid, u.status, u.ai_consent, u.disabled_reason, "
            + "u.created_at, u.updated_at, u.purge_at, "
            + "(SELECT COUNT(*) FROM jobs j WHERE j.user_id = u.id) AS jobs_count, "
            + "(SELECT COUNT(*) FROM applications a WHERE a.user_id = u.id) AS applications_count, "
            + "EXISTS(SELECT 1 FROM notification_consents nc WHERE nc.user_id = u.id "
            + "AND nc.channel = 'WECHAT' AND nc.status = 'GRANTED') AS wechat_consent ";

    /** 列表与计数共用的筛选条件；consent 已由 Service 校验并翻译成两个布尔开关。 */
    String FILTERS = "WHERE u.deleted_at IS NULL "
            + "<if test='q != null and q != \"\"'>"
            + "AND u.nickname LIKE CONCAT('%', #{q}, '%') "
            + "</if>"
            // openid 只允许精确匹配，避免管理员用模糊搜索做前缀推断。
            + "<if test='openid != null and openid != \"\"'>AND u.openid = #{openid} </if>"
            + "<if test='status != null and status != \"\"'>AND u.status = #{status} </if>"
            + "<if test='consentExternal'>AND u.ai_consent = 1 </if>"
            + "<if test='consentWechat'>"
            + "AND EXISTS (SELECT 1 FROM notification_consents nc WHERE nc.user_id = u.id "
            + "AND nc.channel = 'WECHAT' AND nc.status = 'GRANTED') "
            + "</if>";

    /**
     * 用户列表：created_at 倒序游标分页。
     * 调用方传 limit+1 判断是否有下一页；排序键 (created_at, id) 与游标编码一致。
     */
    @Select("<script>"
            + "SELECT " + COLUMNS + "FROM users u " + FILTERS
            + "<if test='cursorCreatedAt != null'>"
            + "AND (u.created_at &lt; #{cursorCreatedAt} OR (u.created_at = #{cursorCreatedAt} "
            + "AND u.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY u.created_at DESC, u.id DESC LIMIT #{limit} OFFSET #{offset}"
            + "</script>")
    List<UserRowEntity> list(@Param("q") String q,
            @Param("openid") String openid,
            @Param("status") String status,
            @Param("consentExternal") boolean consentExternal,
            @Param("consentWechat") boolean consentWechat,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit,
            @Param("offset") int offset);

    /** 与 list 完全相同的筛选口径（不含游标），供 total 使用。 */
    @Select("<script>SELECT COUNT(*) FROM users u " + FILTERS + "</script>")
    long count(@Param("q") String q,
            @Param("openid") String openid,
            @Param("status") String status,
            @Param("consentExternal") boolean consentExternal,
            @Param("consentWechat") boolean consentWechat);

    /** 用户详情：在列表列基础上补简历条目数。 */
    @Select("SELECT " + COLUMNS
            + ", (SELECT COUNT(*) FROM resume_items ri WHERE ri.user_id = u.id) AS resume_items_count "
            + "FROM users u WHERE u.id = #{id} AND u.deleted_at IS NULL")
    UserRowEntity findById(@Param("id") long id);

    /** 该用户最近的审计记录，供详情页「最近操作」区用。 */
    @Select("SELECT id, user_id, admin_id, admin_role, actor_type, action, resource_type, resource_id, "
            + "request_id, ip, result, meta, created_at FROM audit_logs "
            + "WHERE user_id = #{userId} ORDER BY created_at DESC, id DESC LIMIT #{limit}")
    List<AuditLogEntity> recentAudit(@Param("userId") long userId, @Param("limit") int limit);

    /**
     * 禁用/启用：DISABLED 时写 disabled_* 三列，ACTIVE 时清空三列（传 null 即可）。
     * updated_at 显式写入，与用户端 Mapper 保持同一口径（会话时区为 UTC）。
     */
    @Update("UPDATE users SET status = #{status}, disabled_at = #{disabledAt}, "
            + "disabled_reason = #{reason}, disabled_by_admin_id = #{adminId}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND deleted_at IS NULL")
    int updateStatus(@Param("id") long id, @Param("status") String status,
            @Param("disabledAt") LocalDateTime disabledAt, @Param("reason") String reason,
            @Param("adminId") Long adminId);
}