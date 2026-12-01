package com.offerdesk.module.user.account.mapper;

import com.offerdesk.module.user.account.domain.entity.DeletionRequestEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 注销工单 Mapper。
 */
@Mapper
public interface DeletionMapper {

    String COLUMNS = "id, user_id, status, reason, previous_user_status, purge_at, processed_at, "
            + "created_at, updated_at ";

    @Select("SELECT " + COLUMNS + "FROM deletion_requests WHERE user_id = #{userId} "
            + "ORDER BY id DESC LIMIT 1")
    DeletionRequestEntity findLatest(@Param("userId") long userId);

    // 显式写入 created_at，保证 purge_at = created_at + 7 天，
    // 满足表上的 ck_del_purge_window 约束（默认值 CURRENT_TIMESTAMP 会晚于应用侧 now）。
    @Insert("INSERT INTO deletion_requests (user_id, status, reason, purge_at, created_at) "
            + "VALUES (#{userId}, 'COOLING', #{reason}, #{purgeAt}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(DeletionRequestEntity request);

    @Update("UPDATE deletion_requests SET status = 'CANCELED', processed_at = #{processedAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'COOLING'")
    int cancel(@Param("id") long id, @Param("processedAt") LocalDateTime processedAt);

    /** 立即注销前关闭历史冷静期工单，避免旧的未来 purge_at 阻塞清理。 */
    @Update("UPDATE deletion_requests SET status = 'CANCELED', processed_at = #{now}, "
            + "updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND status IN ('COOLING', 'PURGE_QUEUED')")
    int cancelOpen(@Param("userId") long userId, @Param("now") LocalDateTime now);

    /** 立即注销：直接写入已到期的清理工单，供 purge_user 复用。 */
    @Insert("INSERT INTO deletion_requests (user_id, status, reason, purge_at, created_at) "
            + "VALUES (#{userId}, 'PURGE_QUEUED', #{reason}, #{now}, #{now})")
    int insertImmediate(@Param("userId") long userId, @Param("reason") String reason,
            @Param("now") LocalDateTime now);
}
