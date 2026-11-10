package com.offerdesk.module.admin.settings.mapper;

import com.offerdesk.module.admin.admins.domain.entity.AdminAccountRowEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.offerdesk.common.settings.mapper.SystemSettingsMapper;

/**
 * 管理端系统设置写入与管理员账号列表。
 *
 * <p>读取复用用户端 SystemSettingsMapper（同一张表，读口径一致）；
 * 这里只放写入和「管理员与角色」查询。
 */
@Mapper
public interface AdminSettingsMapper {

    /**
     * 整段 JSON 覆盖写入（设置按节保存，避免多字段并发更新互相覆盖）。
     * 行已存在时更新值与操作人；缺失时插入（description 允许为空）。
     */
    @Insert("INSERT INTO system_settings (setting_key, setting_value, description, updated_by_admin_id) "
            + "VALUES (#{settingKey}, #{settingValue}, NULL, #{adminId}) "
            + "ON DUPLICATE KEY UPDATE setting_value = #{settingValue}, "
            + "updated_by_admin_id = #{adminId}, updated_at = CURRENT_TIMESTAMP(3)")
    int upsert(@Param("settingKey") String settingKey, @Param("settingValue") String settingValue,
            @Param("adminId") long adminId);

    /** 管理员与角色列表；不返回口令哈希等敏感列。 */
    @Select("SELECT a.id, a.email, a.display_name, a.status, a.mfa_enabled, "
            + "GROUP_CONCAT(r.code ORDER BY r.code) AS role_codes, a.last_login_at, a.created_at "
            + "FROM admin_users a "
            + "LEFT JOIN admin_user_roles ur ON ur.admin_id = a.id "
            + "LEFT JOIN admin_roles r ON r.id = ur.role_id "
            + "WHERE a.deleted_at IS NULL GROUP BY a.id, a.email, a.display_name, a.status, "
            + "a.mfa_enabled, a.last_login_at, a.created_at ORDER BY a.id")
    List<AdminAccountRowEntity> listAdmins();
}