package com.offerdesk.module.admin.career.mapper;

import com.offerdesk.module.admin.career.domain.entity.AdminCareerTaskEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 管理端异步任务状态读写。 */
@Mapper
public interface AdminCareerTaskMapper {

    String COLUMNS = "id, type, status, total, processed, succeeded, failed, message, "
            + "admin_id, running_key, started_at, finished_at";

    @Insert("INSERT INTO admin_career_tasks (id, type, status, total, processed, succeeded, failed, "
            + "message, admin_id, running_key, started_at) VALUES (#{id}, #{type}, #{status}, "
            + "#{total}, #{processed}, #{succeeded}, #{failed}, #{message}, #{adminId}, "
            + "#{runningKey}, #{startedAt})")
    int insert(AdminCareerTaskEntity task);

    @Select("SELECT " + COLUMNS + " FROM admin_career_tasks WHERE id = #{id} LIMIT 1")
    AdminCareerTaskEntity findById(@Param("id") String id);

    @Select("SELECT " + COLUMNS + " FROM admin_career_tasks WHERE running_key = #{type} LIMIT 1")
    AdminCareerTaskEntity findRunning(@Param("type") String type);

    @Update("UPDATE admin_career_tasks SET processed = #{processed}, updated_at = NOW(3) "
            + "WHERE id = #{id} AND status = 'RUNNING'")
    int updateProgress(@Param("id") String id, @Param("processed") int processed);

    @Update("UPDATE admin_career_tasks SET status = #{status}, total = #{total}, "
            + "processed = #{processed}, succeeded = #{succeeded}, failed = #{failed}, "
            + "message = #{message}, finished_at = #{finishedAt}, running_key = NULL, "
            + "updated_at = NOW(3) WHERE id = #{id}")
    int finish(@Param("id") String id, @Param("status") String status, @Param("total") int total,
            @Param("processed") int processed, @Param("succeeded") int succeeded,
            @Param("failed") int failed, @Param("message") String message,
            @Param("finishedAt") LocalDateTime finishedAt);

    @Update("UPDATE admin_career_tasks SET status = 'FAILED', message = #{message}, "
            + "finished_at = #{finishedAt}, running_key = NULL, updated_at = NOW(3) "
            + "WHERE status = 'RUNNING'")
    int failAllRunning(@Param("message") String message,
            @Param("finishedAt") LocalDateTime finishedAt);

    @Delete("DELETE FROM admin_career_tasks WHERE finished_at IS NOT NULL AND finished_at < #{cutoff}")
    int deleteFinishedBefore(@Param("cutoff") LocalDateTime cutoff);
}
