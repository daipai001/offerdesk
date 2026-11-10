package com.offerdesk.module.user.account.mapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 注销到期清理 Mapper。核心删除逻辑复用数据库中的 purge_user 存储过程，
 * 这里只负责挑选 purge_at 已到期的用户并读取清理校验所需的数据。
 */
@Mapper
public interface PurgeMapper {

    /**
     * 用户表和删除工单的 purge_at 均已到期（用户端立即注销会写入当前时间）的用户。
     *
     * <p>只认 PURGE_QUEUED：COOLING 是冷静期中的待审工单，必须由管理端批准后才允许物理删除，
     * 否则「批准」这一步形同虚设，用户申请在冷静期内就被抹掉。
     */
    @Select("SELECT u.id FROM users u WHERE u.status = 'PENDING_DELETE' "
            + "AND u.deleted_at IS NULL AND u.purge_at IS NOT NULL AND u.purge_at <= #{now} "
            + "AND EXISTS (SELECT 1 FROM deletion_requests d WHERE d.user_id = u.id "
            + "AND d.status = 'PURGE_QUEUED' AND d.purge_at <= #{now}) "
            + "ORDER BY u.purge_at ASC, u.id ASC LIMIT #{limit}")
    List<Long> listDueUserIds(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Select("SELECT purge_at FROM users WHERE id = #{userId} AND deleted_at IS NULL")
    LocalDateTime findUserPurgeAt(@Param("userId") long userId);

    /** 已批准待清理的工单数量与最早到期时间；没有工单时 count=0、min=null。 */
    @Select("SELECT COUNT(*) AS ticket_count, MIN(purge_at) AS min_purge_at FROM deletion_requests "
            + "WHERE user_id = #{userId} AND status = 'PURGE_QUEUED'")
    Map<String, Object> findTicketSummary(@Param("userId") long userId);

    /** 调用数据库存储过程：清空用户业务数据，保留脱敏工单与导出记录。 */
    @Update("CALL purge_user(#{userId})")
    int purgeUser(@Param("userId") long userId);
}
