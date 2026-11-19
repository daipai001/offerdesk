package com.offerdesk.module.admin.settings.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 管理端系统设置写入。
 *
 * <p>读取复用用户端 SystemSettingsMapper（同一张表，读口径一致）；
 * 管理员账号列表属于 admins 模块，已移到 AdminAccountMapper。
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
}
