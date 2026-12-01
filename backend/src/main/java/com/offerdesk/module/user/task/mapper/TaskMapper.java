package com.offerdesk.module.user.task.mapper;

import com.offerdesk.module.user.task.domain.entity.TaskEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
/**
 * 跟进任务的 MyBatis Mapper。
 */
@Mapper
public interface TaskMapper {

    String JOINS = "LEFT JOIN jobs j ON j.id = t.job_id AND j.user_id = t.user_id "
            + "LEFT JOIN applications a ON a.id = t.application_id AND a.user_id = t.user_id "
            + "LEFT JOIN jobs aj ON aj.id = a.job_id AND aj.user_id = t.user_id ";

    String COLUMNS = "t.id, t.user_id, t.application_id, t.job_id, t.task_type, t.plan_at, t.status, "
            + "t.done_at, t.result, t.note, t.suggested_message, t.snooze_count, "
            + "COALESCE(j.company, aj.company) AS company, COALESCE(j.title, aj.title) AS title ";

    @Select("<script>"
            + "SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.user_id = #{userId} AND t.status = 'PENDING' AND t.plan_at &lt; #{endOfDayUtc} "
            + "<if test='includeOverdue == false'>AND t.plan_at &gt;= #{startOfDayUtc} </if>"
            + "ORDER BY t.plan_at ASC, t.id ASC LIMIT 100"
            + "</script>")
    List<TaskEntity> listDue(@Param("userId") long userId,
            @Param("startOfDayUtc") LocalDateTime startOfDayUtc,
            @Param("endOfDayUtc") LocalDateTime endOfDayUtc,
            @Param("includeOverdue") boolean includeOverdue);

    @Select("<script>"
            + "SELECT COUNT(*) FROM follow_up_tasks t "
            + "WHERE t.user_id = #{userId} AND t.status = 'PENDING' AND t.plan_at &lt; #{endOfDayUtc} "
            + "<if test='includeOverdue == false'>AND t.plan_at &gt;= #{startOfDayUtc} </if>"
            + "</script>")
    long countPending(@Param("userId") long userId,
            @Param("startOfDayUtc") LocalDateTime startOfDayUtc,
            @Param("endOfDayUtc") LocalDateTime endOfDayUtc,
            @Param("includeOverdue") boolean includeOverdue);

    @Select("SELECT COUNT(*) FROM follow_up_tasks "
            + "WHERE user_id = #{userId} AND status = 'PENDING' AND plan_at < #{startOfDayUtc}")
    long countOverdue(@Param("userId") long userId, @Param("startOfDayUtc") LocalDateTime startOfDayUtc);

    /** 全部待办数量，不看日期，供看板统计。 */
    @Select("SELECT COUNT(*) FROM follow_up_tasks WHERE user_id = #{userId} AND status = 'PENDING'")
    long countAllPending(@Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM follow_up_tasks "
            + "WHERE user_id = #{userId} AND status = 'DONE' "
            + "AND done_at >= #{startOfDayUtc} AND done_at < #{endOfDayUtc}")
    long countDoneToday(@Param("userId") long userId,
            @Param("startOfDayUtc") LocalDateTime startOfDayUtc,
            @Param("endOfDayUtc") LocalDateTime endOfDayUtc);

    @Select("SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.id = #{id} AND t.user_id = #{userId} LIMIT 1")
    TaskEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Update("UPDATE follow_up_tasks SET status = #{status}, done_at = #{doneAt}, result = #{result}, "
            + "note = #{note}, suggested_message = #{suggestedMessage}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND status = 'PENDING'")
    int completePending(@Param("userId") long userId, @Param("id") long id,
            @Param("status") String status, @Param("doneAt") LocalDateTime doneAt,
            @Param("result") String result, @Param("note") String note,
            @Param("suggestedMessage") String suggestedMessage);

    @Select("<script>"
            + "SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.user_id = #{userId} AND t.status = 'PENDING' AND t.application_id IN "
            + "<foreach item='appId' collection='applicationIds' open='(' separator=',' close=')'>"
            + "#{appId}</foreach> "
            + "ORDER BY t.plan_at ASC, t.id ASC"
            + "</script>")
    List<TaskEntity> listPendingByApplicationIds(@Param("userId") long userId,
            @Param("applicationIds") List<Long> applicationIds);

    @Select("SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.user_id = #{userId} AND t.status = 'PENDING' "
            + "ORDER BY t.plan_at ASC, t.id ASC LIMIT 100")
    List<TaskEntity> listAllPending(@Param("userId") long userId);

    @Select("SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.user_id = #{userId} AND t.status = 'DONE' "
            + "ORDER BY t.done_at DESC, t.id DESC LIMIT 50")
    List<TaskEntity> listDone(@Param("userId") long userId, @Param("limit") int limit);

    @Insert("INSERT INTO follow_up_tasks (user_id, application_id, job_id, task_type, plan_at, status, "
            + "idempotency_key) VALUES (#{userId}, #{applicationId}, #{jobId}, 'SILENT_7D', #{planAt}, "
            + "'PENDING', #{idempotencyKey})")
    int insertSilenceTask(@Param("userId") long userId, @Param("applicationId") long applicationId,
            @Param("jobId") long jobId, @Param("planAt") LocalDateTime planAt,
            @Param("idempotencyKey") String idempotencyKey);

    /** 通用任务插入：提醒引擎与面试完成共用，application_id / job_id 允许其一为空。 */
    @Insert("INSERT INTO follow_up_tasks (user_id, application_id, job_id, task_type, plan_at, status, "
            + "idempotency_key) VALUES (#{userId}, #{applicationId,jdbcType=BIGINT}, "
            + "#{jobId,jdbcType=BIGINT}, #{taskType}, #{planAt}, 'PENDING', #{idempotencyKey})")
    int insertTask(@Param("userId") long userId, @Param("applicationId") Long applicationId,
            @Param("jobId") Long jobId, @Param("taskType") String taskType,
            @Param("planAt") LocalDateTime planAt, @Param("idempotencyKey") String idempotencyKey);

    /** 关闭提醒后重新打开时，把同一幂等键下被取消的任务恢复为待办。 */
    @Update("UPDATE follow_up_tasks SET status = 'PENDING', plan_at = #{planAt}, done_at = NULL, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND idempotency_key = #{idempotencyKey} AND status = 'CANCELED'")
    int reactivateCanceled(@Param("userId") long userId,
            @Param("idempotencyKey") String idempotencyKey, @Param("planAt") LocalDateTime planAt);

    /** 按幂等键查任务状态，避免定时扫描反复触发唯一键冲突。 */
    @Select("SELECT status FROM follow_up_tasks WHERE user_id = #{userId} "
            + "AND idempotency_key = #{idempotencyKey} LIMIT 1")
    String findStatusByKey(@Param("userId") long userId, @Param("idempotencyKey") String idempotencyKey);

    /** 同一投递下是否已有同类型未完成任务，提醒引擎用于避免重复生成。 */
    @Select("SELECT COUNT(*) FROM follow_up_tasks WHERE user_id = #{userId} AND application_id = #{applicationId} "
            + "AND task_type = #{taskType} AND status = 'PENDING'")
    int countPendingByApplication(@Param("userId") long userId,
            @Param("applicationId") long applicationId, @Param("taskType") String taskType);

    /** 同一岗位下是否已有同类型未完成任务，供截止提醒去重。 */
    @Select("SELECT COUNT(*) FROM follow_up_tasks WHERE user_id = #{userId} AND job_id = #{jobId} "
            + "AND task_type = #{taskType} AND status = 'PENDING'")
    int countPendingByJob(@Param("userId") long userId,
            @Param("jobId") long jobId, @Param("taskType") String taskType);

    /** 待推送任务：已到计划时间、仍待办、且还没有推送记录。 */
    @Select("SELECT " + COLUMNS + "FROM follow_up_tasks t " + JOINS
            + "WHERE t.status = 'PENDING' AND t.notified_at IS NULL AND t.plan_at <= #{now} "
            + "ORDER BY t.plan_at ASC, t.id ASC LIMIT #{limit}")
    List<TaskEntity> listNotifyCandidates(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /** 标记已推送；重复调度不会再次发送。 */
    @Update("UPDATE follow_up_tasks SET notified_at = #{notifiedAt} WHERE id = #{id} "
            + "AND user_id = #{userId} AND status = 'PENDING' AND notified_at IS NULL")
    int markNotified(@Param("userId") long userId, @Param("id") long id,
            @Param("notifiedAt") LocalDateTime notifiedAt);

    /** 顺延任务：最多 2 次，只能操作未完成任务。 */
    @Update("UPDATE follow_up_tasks SET plan_at = #{planAt}, snooze_count = snooze_count + 1, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND user_id = #{userId} "
            + "AND status = 'PENDING' AND snooze_count < 2")
    int snooze(@Param("userId") long userId, @Param("id") long id,
            @Param("planAt") LocalDateTime planAt);

    /** 关闭提醒规则时，取消该类型尚未完成的任务。 */
    @Update("UPDATE follow_up_tasks SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND task_type = #{taskType} AND status = 'PENDING'")
    int cancelPendingByType(@Param("userId") long userId, @Param("taskType") String taskType);

    /** 删除岗位时取消该岗位所有未完成待办，避免任务中心继续展示已删除岗位。 */
    @Update("UPDATE follow_up_tasks SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND job_id = #{jobId} AND status = 'PENDING'")
    int cancelPendingByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 删除面试时取消该场面试生成的感谢/复盘待办。 */
    @Update("UPDATE follow_up_tasks SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND idempotency_key LIKE CONCAT(#{prefix}, '%') "
            + "AND status = 'PENDING'")
    int cancelPendingByKeyPrefix(@Param("userId") long userId, @Param("prefix") String prefix);

    /** 写完一条复盘后只完成最近的一条 REVIEW 任务，避免把同投递下多轮复盘全部标完成。 */
    @Update("UPDATE follow_up_tasks SET status = 'DONE', done_at = #{doneAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND application_id = #{applicationId} AND task_type = #{taskType} AND status = 'PENDING' "
            + "ORDER BY plan_at DESC, id DESC LIMIT 1")
    int completeLatestPendingByType(@Param("userId") long userId, @Param("applicationId") long applicationId,
            @Param("taskType") String taskType, @Param("doneAt") LocalDateTime doneAt);

    /** 记录投递后完成该岗位的截止提醒。 */
    @Update("UPDATE follow_up_tasks SET status = 'DONE', done_at = #{doneAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE user_id = #{userId} "
            + "AND job_id = #{jobId} AND task_type = #{taskType} AND status = 'PENDING'")
    int completePendingByJob(@Param("userId") long userId, @Param("jobId") long jobId,
            @Param("taskType") String taskType, @Param("doneAt") LocalDateTime doneAt);
}
