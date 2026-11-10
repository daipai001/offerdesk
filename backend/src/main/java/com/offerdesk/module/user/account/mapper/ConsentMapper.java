package com.offerdesk.module.user.account.mapper;

import com.offerdesk.module.user.account.domain.entity.ConsentEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 微信订阅授权 Mapper，按 user + channel + template 唯一。
 */
@Mapper
public interface ConsentMapper {

    @Select("SELECT status, quota FROM notification_consents "
            + "WHERE user_id = #{userId} AND channel = 'WECHAT' AND template_id = #{templateId} LIMIT 1")
    ConsentEntity find(@Param("userId") long userId, @Param("templateId") String templateId);

    @Insert("INSERT INTO notification_consents (user_id, channel, template_id, status, quota, authorized_at) "
            + "VALUES (#{userId}, 'WECHAT', #{templateId}, #{status}, #{quota}, #{authorizedAt})")
    int insert(@Param("userId") long userId, @Param("templateId") String templateId,
            @Param("status") String status, @Param("quota") int quota,
            @Param("authorizedAt") LocalDateTime authorizedAt);

    @Update("UPDATE notification_consents SET status = #{status}, quota = #{quota}, "
            + "authorized_at = #{authorizedAt}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND channel = 'WECHAT' AND template_id = #{templateId}")
    int update(@Param("userId") long userId, @Param("templateId") String templateId,
            @Param("status") String status, @Param("quota") int quota,
            @Param("authorizedAt") LocalDateTime authorizedAt);

    /** 发送成功后消耗一次订阅额度。 */
    @Update("UPDATE notification_consents SET quota = GREATEST(quota - 1, 0), "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND channel = 'WECHAT' AND template_id = #{templateId} AND quota > 0")
    int consumeQuota(@Param("userId") long userId, @Param("templateId") String templateId);

    /** 微信返回用户拒收时，把授权状态改为 DENIED 并清空额度。 */
    @Update("UPDATE notification_consents SET status = 'DENIED', quota = 0, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND channel = 'WECHAT' AND template_id = #{templateId}")
    int markDenied(@Param("userId") long userId, @Param("templateId") String templateId);
}
