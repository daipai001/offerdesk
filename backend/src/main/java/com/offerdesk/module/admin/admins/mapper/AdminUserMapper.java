package com.offerdesk.module.admin.admins.mapper;

import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理员账号与 RBAC 的 MyBatis Mapper。
 *
 * <p>只放管理端特有的 SQL；管理端读用户数据时复用用户端已有的 Mapper，
 * 避免同一段查询在两边各写一遍。
 */
@Mapper
public interface AdminUserMapper {

    String COLUMNS = "id, email, password_hash, display_name, status, mfa_enabled, mfa_secret_ref, "
            + "failed_login_count, locked_until, last_login_at";

    @Select("SELECT " + COLUMNS + " FROM admin_users WHERE email = #{email} AND deleted_at IS NULL LIMIT 1")
    AdminUserEntity findByEmail(@Param("email") String email);

    @Select("SELECT " + COLUMNS + " FROM admin_users WHERE id = #{id} AND deleted_at IS NULL")
    AdminUserEntity findById(@Param("id") long id);

    /** 角色码，例如 OPS_ADMIN / OPS_VIEWER / SECURITY_AUDITOR。 */
    @Select("SELECT r.code FROM admin_roles r "
            + "JOIN admin_user_roles ur ON ur.role_id = r.id "
            + "WHERE ur.admin_id = #{adminId} ORDER BY r.code")
    List<String> findRoleCodes(@Param("adminId") long adminId);

    /** 角色带来的全部权限码，例如 user.read / user.status / rule.publish。 */
    @Select("SELECT DISTINCT p.code FROM admin_permissions p "
            + "JOIN admin_role_permissions rp ON rp.permission_id = p.id "
            + "JOIN admin_user_roles ur ON ur.role_id = rp.role_id "
            + "WHERE ur.admin_id = #{adminId} ORDER BY p.code")
    List<String> findPermissionCodes(@Param("adminId") long adminId);

    /**
     * 登录成功：重置失败计数、解除锁定并记录最近登录时间。
     * 时间由调用方传入 UTC 时钟，与数据库会话时区（UTC）保持同一套基准。
     */
    @Update("UPDATE admin_users SET failed_login_count = 0, locked_until = NULL, "
            + "last_login_at = #{lastLoginAt} WHERE id = #{id} AND deleted_at IS NULL")
    int markLoginSuccess(@Param("id") long id, @Param("lastLoginAt") LocalDateTime lastLoginAt);

    /**
     * 登录失败：计数加一，达到阈值时写入锁定到期时间。
     * 计数与判定放在同一条 UPDATE 里，避免并发登录时各读各的旧值。
     */
    @Update("UPDATE admin_users SET failed_login_count = failed_login_count + 1, "
            + "locked_until = IF(failed_login_count + 1 >= #{maxAttempts}, #{lockedUntil}, locked_until) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int markLoginFailure(@Param("id") long id, @Param("maxAttempts") int maxAttempts,
            @Param("lockedUntil") LocalDateTime lockedUntil);

    /**
     * 绑定或解除 MFA：绑定写加密后的密钥并置 1，解绑清空密钥并置 0。
     * 只由服务端生成/校验后的流程调用，接口出参永不回显 mfa_secret_ref。
     */
    @Update("UPDATE admin_users SET mfa_enabled = #{enabled}, mfa_secret_ref = #{secretRef} "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateMfa(@Param("id") long id, @Param("enabled") boolean enabled,
            @Param("secretRef") String secretRef);
}