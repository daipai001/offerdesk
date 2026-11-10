package com.offerdesk.common.settings.mapper;

import com.offerdesk.common.settings.domain.SystemSettingEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.offerdesk.module.admin.settings.mapper.AdminSettingsMapper;

/**
 * 系统设置读取。写入主要在管理端（admin/mapper/AdminSettingsMapper）；
 * 这里只保留启动时把历史明文密钥迁移为密文的单行更新。
 */
@Mapper
public interface SystemSettingsMapper {

    @Select("SELECT setting_key, setting_value, updated_at FROM system_settings ORDER BY setting_key")
    List<SystemSettingEntity> findAll();

    @Select("SELECT setting_value FROM system_settings WHERE setting_key = #{key} LIMIT 1")
    String findValue(@Param("key") String key);

    /** 仅用于启动迁移：把历史明文配置原地替换为密文，不改 updated_by_admin_id。 */
    @Update("UPDATE system_settings SET setting_value = #{value} WHERE setting_key = #{key}")
    int updateValue(@Param("key") String key, @Param("value") String value);

    /**
     * 加锁读取全部设置行。设置按节整段 JSON 覆盖保存（读改写），
     * 两个管理员同时改同一节的不同字段时，后提交的一方会把先提交的字段覆盖掉；
     * 写入前先锁行，让后到的请求排队读到前一次已提交的内容。
     */
    @Select("SELECT setting_key, setting_value, updated_at FROM system_settings FOR UPDATE")
    List<SystemSettingEntity> findAllForUpdate();
}