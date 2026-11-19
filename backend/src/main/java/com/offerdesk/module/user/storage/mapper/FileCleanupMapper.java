package com.offerdesk.module.user.storage.mapper;

import com.offerdesk.module.user.storage.domain.entity.FileCleanupTaskEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 文件清理 outbox 的读写；任务以 (user_id, storage_type, prefix) 幂等。 */
@Mapper
public interface FileCleanupMapper {

    @Insert("INSERT INTO file_cleanup_tasks (user_id, storage_type, prefix, status) "
            + "VALUES (#{userId}, #{storageType}, #{prefix}, 'WAITING') "
            + "ON DUPLICATE KEY UPDATE updated_at = CURRENT_TIMESTAMP(3)")
    int enqueue(@Param("userId") long userId, @Param("storageType") String storageType,
            @Param("prefix") String prefix);

    @Update("UPDATE file_cleanup_tasks SET status = 'READY', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND status = 'WAITING'")
    int markReadyForUser(@Param("userId") long userId);

    /**
     * 进程在“数据库已删、任务未置 READY”之间崩溃时，用户已不存在，可安全推进。
     */
    @Update("UPDATE file_cleanup_tasks t LEFT JOIN users u ON u.id = t.user_id "
            + "SET t.status = 'READY', t.updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE t.status = 'WAITING' AND u.id IS NULL")
    int promoteOrphans();

    @Select("SELECT * FROM file_cleanup_tasks WHERE status = 'READY' "
            + "AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "ORDER BY id LIMIT #{limit}")
    List<FileCleanupTaskEntity> listReady(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Select("SELECT * FROM file_cleanup_tasks WHERE user_id = #{userId} "
            + "AND status IN ('WAITING', 'READY') ORDER BY id")
    List<FileCleanupTaskEntity> listPendingForUser(@Param("userId") long userId);

    @Update("UPDATE file_cleanup_tasks SET status = 'DONE', completed_at = CURRENT_TIMESTAMP(3), "
            + "updated_at = CURRENT_TIMESTAMP(3), last_error = NULL, next_retry_at = NULL "
            + "WHERE id = #{id}")
    int markDone(@Param("id") long id);

    @Update("UPDATE file_cleanup_tasks SET status = #{status}, attempts = attempts + 1, "
            + "last_error = #{lastError}, next_retry_at = #{nextRetryAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id}")
    int markFailure(@Param("id") long id, @Param("status") String status,
            @Param("lastError") String lastError, @Param("nextRetryAt") LocalDateTime nextRetryAt);
}
