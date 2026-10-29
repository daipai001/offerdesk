package com.offerdesk.user.mapper;

import com.offerdesk.user.entity.SystemSettingEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 系统设置读取。写入在管理端（admin/mapper/AdminSettingsMapper），这里只读。
 */
@Mapper
public interface SystemSettingsMapper {

    @Select("SELECT setting_key, setting_value, updated_at FROM system_settings ORDER BY setting_key")
    List<SystemSettingEntity> findAll();

    @Select("SELECT setting_value FROM system_settings WHERE setting_key = #{key} LIMIT 1")
    String findValue(@Param("key") String key);
}