package com.offerdesk.module.user.account.mapper;

import com.offerdesk.module.user.account.domain.entity.ConsentEntity;
import com.offerdesk.module.user.account.domain.entity.UserEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
/**
 * 用户、协议版本与通知授权的 MyBatis Mapper。
 */
@Mapper
public interface UserMapper {

    String COLUMNS = "id, openid, unionid, nickname, avatar_url, city, desensitize_before_parse, "
            + "ai_consent, status, agreement_version, purge_at, created_at, updated_at, deleted_at";

    @Select("SELECT " + COLUMNS + " FROM users WHERE openid = #{openid} AND deleted_at IS NULL LIMIT 1")
    UserEntity findByOpenid(@Param("openid") String openid);

    @Select("SELECT " + COLUMNS + " FROM users WHERE id = #{id} AND deleted_at IS NULL")
    UserEntity findById(@Param("id") long id);

    /** 串行化同一用户的简历管理操作，避免并发创建/删除/切换撞唯一键。 */
    @Select("SELECT id FROM users WHERE id = #{id} AND deleted_at IS NULL FOR UPDATE")
    Long lockById(@Param("id") long id);

    @Insert("INSERT INTO users (openid, unionid, nickname, status, agreement_version, ai_consent) "
            + "VALUES (#{openid}, #{unionid}, #{nickname}, #{status}, #{agreementVersion}, #{aiConsent})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(UserEntity user);

    @Update("UPDATE users SET agreement_version = #{agreementVersion}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateAgreement(@Param("id") long id, @Param("agreementVersion") String agreementVersion);

    @Update("UPDATE users SET nickname = #{nickname}, city = #{city}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateProfile(@Param("id") long id, @Param("nickname") String nickname, @Param("city") String city);

    /** 注销申请与撤销时同步 users.status 与 purge_at。 */
    @Update("UPDATE users SET status = #{status}, purge_at = #{purgeAt}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateDeletion(@Param("id") long id, @Param("status") String status,
            @Param("purgeAt") LocalDateTime purgeAt);

    /**
     * 恢复到注销前状态：管理端工单可能来自 DISABLED 账号，撤销时必须恢复 DISABLED，
     * 不能无条件激活。仅当用户仍停在本次工单的 purge_at 上时生效。
     */
    @Update("UPDATE users SET status = #{status}, purge_at = NULL, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL AND status = 'PENDING_DELETE' "
            + "AND purge_at = #{purgeAt}")
    int restoreFromDeletion(@Param("id") long id, @Param("purgeAt") LocalDateTime purgeAt,
            @Param("status") String status);

    @Update("UPDATE users SET avatar_url = #{avatarUrl}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateAvatar(@Param("id") long id, @Param("avatarUrl") String avatarUrl);

    @Update("UPDATE users SET desensitize_before_parse = #{enabled}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateDesensitize(@Param("id") long id, @Param("enabled") boolean enabled);

    @Update("UPDATE users SET ai_consent = #{enabled}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND deleted_at IS NULL")
    int updateAiConsent(@Param("id") long id, @Param("enabled") boolean enabled);

    @Select("SELECT COUNT(*) FROM jobs WHERE user_id = #{userId} AND deleted_at IS NULL")
    long countJobs(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM applications WHERE user_id = #{userId}")
    long countApplications(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM follow_up_tasks WHERE user_id = #{userId} AND status = 'PENDING' "
            + "AND plan_at <= #{endOfDayUtc}")
    long countTasksDue(@Param("userId") long userId, @Param("endOfDayUtc") LocalDateTime endOfDayUtc);

    @Select("SELECT status, quota FROM notification_consents WHERE user_id = #{userId} AND channel = 'WECHAT' "
            + "ORDER BY updated_at DESC LIMIT 1")
    ConsentEntity findWechatConsent(@Param("userId") long userId);
}
