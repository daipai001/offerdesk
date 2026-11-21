package com.offerdesk.module.admin.admins.mapper;

import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import com.offerdesk.module.admin.admins.domain.entity.AdminUserEntity;
import com.offerdesk.module.admin.admins.domain.entity.RoleRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 管理员账号写接口与角色选项（admin.manage / admin.read）。
 *
 * <p>读单个账号与角色码复用 {@link AdminUserMapper}（登录链路同一套 SQL）；
 * 这里只放写操作、账号行回读与角色选项查询。
 */
@Mapper
public interface AdminAccountMapper {

    /** 邮箱唯一性覆盖已软删除账号（uk_admin_email 是全局唯一）。 */
    @Select("SELECT id FROM admin_users WHERE email = #{email} LIMIT 1")
    Long findIdByEmail(@Param("email") String email);

    @Insert("INSERT INTO admin_users (email, password_hash, display_name, status) "
            + "VALUES (#{email}, #{passwordHash}, #{displayName}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(AdminUserEntity user);

    @Update("UPDATE admin_users SET display_name = #{displayName}, status = #{status}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND deleted_at IS NULL")
    int updateProfile(@Param("id") long id, @Param("displayName") String displayName,
            @Param("status") String status);

    /** 重置口令并清空失败计数与锁定（口令哈希由调用方传入）。 */
    @Update("UPDATE admin_users SET password_hash = #{passwordHash}, failed_login_count = 0, "
            + "locked_until = NULL, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int resetPassword(@Param("id") long id, @Param("passwordHash") String passwordHash);

    /** 软删除：行保留、状态置 DISABLED，历史审计仍可追溯。 */
    @Update("UPDATE admin_users SET status = 'DISABLED', deleted_at = #{deletedAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND deleted_at IS NULL")
    int softDelete(@Param("id") long id, @Param("deletedAt") LocalDateTime deletedAt);

    @Delete("DELETE FROM admin_user_roles WHERE admin_id = #{adminId}")
    int deleteRoles(@Param("adminId") long adminId);

    /** 按角色码授权；未知角色码不会插入任何行（调用方已校验取值）。 */
    @Insert("INSERT INTO admin_user_roles (admin_id, role_id) "
            + "SELECT #{adminId}, r.id FROM admin_roles r WHERE r.code = #{roleCode}")
    int insertRole(@Param("adminId") long adminId, @Param("roleCode") String roleCode);

    /**
     * 除指定账号外仍有多少个 ACTIVE 的 OPS_ADMIN —— 「系统必须保留至少一个」的护栏依据。
     */
    @Select("SELECT a.id FROM admin_users a "
            + "JOIN admin_user_roles ur ON ur.admin_id = a.id "
            + "JOIN admin_roles r ON r.id = ur.role_id "
            + "WHERE r.code = 'OPS_ADMIN' AND a.status = 'ACTIVE' AND a.deleted_at IS NULL FOR UPDATE")
    List<Long> lockActiveOpsAdmins();

    @Select("SELECT COUNT(*) FROM admin_users a "
            + "JOIN admin_user_roles ur ON ur.admin_id = a.id "
            + "JOIN admin_roles r ON r.id = ur.role_id "
            + "WHERE r.code = 'OPS_ADMIN' AND a.status = 'ACTIVE' AND a.deleted_at IS NULL "
            + "AND a.id <> #{excludeId}")
    long countOtherActiveOpsAdmins(@Param("excludeId") long excludeId);

    /** 账号行回读（含软删除账号，删除接口要返回 DISABLED 的 VO）。 */
    @Select("SELECT a.id, a.email, a.display_name, a.status, a.mfa_enabled, "
            + "GROUP_CONCAT(r.code ORDER BY r.code) AS role_codes, a.last_login_at, a.created_at "
            + "FROM admin_users a "
            + "LEFT JOIN admin_user_roles ur ON ur.admin_id = a.id "
            + "LEFT JOIN admin_roles r ON r.id = ur.role_id "
            + "WHERE a.id = #{id} "
            + "GROUP BY a.id, a.email, a.display_name, a.status, a.mfa_enabled, a.last_login_at, a.created_at")
    AdminAccountRowEntity findRowById(@Param("id") long id);

    /** 管理员与角色列表，供 /admin/admins 使用。 */
    @Select("SELECT a.id, a.email, a.display_name, a.status, a.mfa_enabled, "
            + "GROUP_CONCAT(r.code ORDER BY r.code) AS role_codes, a.last_login_at, a.created_at "
            + "FROM admin_users a "
            + "LEFT JOIN admin_user_roles ur ON ur.admin_id = a.id "
            + "LEFT JOIN admin_roles r ON r.id = ur.role_id "
            + "WHERE a.deleted_at IS NULL GROUP BY a.id, a.email, a.display_name, a.status, "
            + "a.mfa_enabled, a.last_login_at, a.created_at ORDER BY a.id")
    List<AdminAccountRowEntity> listRows();

    /** 角色选项：权限数量用子查询，避免再拉一遍权限明细。 */
    @Select("SELECT r.code, r.name, r.description, "
            + "(SELECT COUNT(*) FROM admin_role_permissions rp WHERE rp.role_id = r.id) AS permission_count "
            + "FROM admin_roles r ORDER BY r.id")
    List<RoleRowEntity> listRoles();
}
