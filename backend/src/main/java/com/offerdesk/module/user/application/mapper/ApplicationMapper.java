package com.offerdesk.module.user.application.mapper;

import com.offerdesk.module.user.application.domain.entity.ApplicationEntity;
import com.offerdesk.module.user.application.domain.entity.ApplicationEventEntity;
import com.offerdesk.module.user.application.domain.entity.NewApplicationEntity;
import com.offerdesk.module.user.application.domain.vo.ApplicationStageVO;
import com.offerdesk.module.user.stats.domain.vo.ChannelCountVO;
import com.offerdesk.module.user.application.domain.vo.StatusCountVO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
/**
 * 投递与状态事件的 MyBatis Mapper。
 */
@Mapper
public interface ApplicationMapper {

    String COLUMNS = "a.id, a.user_id, a.job_id, a.application_channel, j.company, j.title, j.city, "
            + "j.job_family, a.current_status, a.applied_at, a.status_changed_at, a.match_score, a.report_id, "
            + "a.resume_version_id, rv.resume_id AS resume_id, rv.name AS resume_version_name, "
            + "r.name AS resume_name, r.deleted_at AS resume_deleted_at, a.version ";

    String JOINS = "JOIN jobs j ON j.id = a.job_id AND j.user_id = a.user_id "
            + "LEFT JOIN resume_versions rv ON rv.id = a.resume_version_id AND rv.user_id = a.user_id "
            + "LEFT JOIN resumes r ON r.id = rv.resume_id AND r.user_id = rv.user_id ";

    @Select("<script>"
            + "SELECT " + COLUMNS + "FROM applications a " + JOINS
            + "WHERE a.user_id = #{userId} "
            + "<if test='statuses != null and statuses.size() > 0'>"
            + "AND a.current_status IN "
            + "<foreach item='status' collection='statuses' open='(' separator=',' close=')'>"
            + "#{status}</foreach> "
            + "</if>"
            + "<if test='jobFamily != null and jobFamily != \"\"'>AND j.job_family = #{jobFamily} </if>"
            + "<if test='overdue != null and overdue'>"
            + "AND EXISTS (SELECT 1 FROM follow_up_tasks t WHERE t.application_id = a.id "
            + "AND t.user_id = a.user_id AND t.status = 'PENDING' AND t.plan_at &lt; #{now}) "
            + "</if>"
            + "<if test='appliedAfter != null'>AND a.applied_at &gt;= #{appliedAfter} </if>"
            + "<if test='q != null and q != \"\"'>"
            + "AND (j.company LIKE CONCAT('%', #{q}, '%') OR j.title LIKE CONCAT('%', #{q}, '%')) "
            + "</if>"
            + "<if test='cursorAppliedAt != null'>"
            + "AND (a.applied_at &lt; #{cursorAppliedAt} OR (a.applied_at = #{cursorAppliedAt} "
            + "AND a.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY a.applied_at DESC, a.id DESC LIMIT #{limit}"
            + "</script>")
    List<ApplicationEntity> list(@Param("userId") long userId,
            @Param("statuses") List<String> statuses,
            @Param("jobFamily") String jobFamily,
            @Param("overdue") Boolean overdue,
            @Param("appliedAfter") LocalDateTime appliedAfter,
            @Param("q") String q,
            @Param("now") LocalDateTime now,
            @Param("cursorAppliedAt") LocalDateTime cursorAppliedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit);

    @Select("SELECT current_status AS status, COUNT(*) AS total FROM applications "
            + "WHERE user_id = #{userId} GROUP BY current_status")
    List<StatusCountVO> counts(@Param("userId") long userId);

    /** 进行中的投递数（不含已接受、被拒、放弃 Offer、放弃投递）。 */
    @Select("SELECT COUNT(*) FROM applications WHERE user_id = #{userId} "
            + "AND current_status IN ('APPLIED','VIEWED','ASSESSMENT','TECH1','TECH2','HR','OFFER','NO_RESPONSE')")
    long countActive(@Param("userId") long userId);

    /** 按投递渠道分组计数，供看板来源分布使用。 */
    @Select("SELECT application_channel AS channel, COUNT(*) AS total FROM applications "
            + "WHERE user_id = #{userId} GROUP BY application_channel")
    List<ChannelCountVO> countByChannel(@Param("userId") long userId);

    /**
     * 汇总每条投递出现过的全部状态：时间线事件 + 当前状态。
     * 这样即使投递已经结束，也能保留它曾到达的最高阶段。
     */
    @Select("SELECT application_id AS applicationId, status FROM ("
            + "SELECT application_id, to_status AS status FROM application_events "
            + "WHERE user_id = #{userId} AND to_status IS NOT NULL "
            + "UNION SELECT id AS application_id, current_status AS status FROM applications "
            + "WHERE user_id = #{userId}) stages")
    List<ApplicationStageVO> listStages(@Param("userId") long userId);

    @Select("SELECT application_id AS applicationId, status FROM ("
            + "SELECT e.application_id, e.to_status AS status FROM application_events e "
            + "JOIN applications a ON a.id = e.application_id AND a.user_id = e.user_id "
            + "WHERE e.user_id = #{userId} AND e.to_status IS NOT NULL AND a.applied_at <= #{cutoff} "
            + "UNION SELECT id AS application_id, current_status AS status FROM applications "
            + "WHERE user_id = #{userId} AND applied_at <= #{cutoff}) stages")
    List<ApplicationStageVO> listMaturedStages(@Param("userId") long userId,
            @Param("cutoff") LocalDateTime cutoff);

    @Select("SELECT " + COLUMNS + "FROM applications a " + JOINS
            + "WHERE a.id = #{id} AND a.user_id = #{userId} LIMIT 1")
    ApplicationEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT id FROM applications WHERE user_id = #{userId} AND job_id = #{jobId} LIMIT 1")
    Long findIdByJob(@Param("userId") long userId, @Param("jobId") long jobId);

    @Insert("INSERT INTO applications (user_id, job_id, application_channel, resume_version_id, current_status, "
            + "applied_at, status_changed_at, match_score, report_id, version) VALUES "
            + "(#{userId}, #{jobId}, #{applicationChannel}, #{resumeVersionId}, 'APPLIED', "
            + "#{appliedAt}, #{appliedAt}, #{matchScore}, #{reportId}, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(NewApplicationEntity application);

    @Select("SELECT COALESCE(MAX(seq), 0) FROM application_events "
            + "WHERE application_id = #{applicationId} AND user_id = #{userId}")
    int maxSeq(@Param("userId") long userId, @Param("applicationId") long applicationId);

    @Insert("INSERT INTO application_events (application_id, user_id, seq, event_type, from_status, "
            + "to_status, actor, note, occurred_at) VALUES (#{applicationId}, #{userId}, #{seq}, "
            + "#{eventType}, #{fromStatus}, #{toStatus}, #{actor}, #{note}, #{occurredAt})")
    int insertEvent(@Param("applicationId") long applicationId, @Param("userId") long userId,
            @Param("seq") int seq, @Param("eventType") String eventType,
            @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
            @Param("actor") String actor, @Param("note") String note,
            @Param("occurredAt") LocalDateTime occurredAt);

    @Select("SELECT id, application_id, user_id, seq, event_type, from_status, to_status, actor, note, "
            + "occurred_at FROM application_events WHERE application_id = #{applicationId} "
            + "AND user_id = #{userId} ORDER BY seq ASC")
    List<ApplicationEventEntity> listEvents(@Param("userId") long userId,
            @Param("applicationId") long applicationId);

    @Update("UPDATE applications SET current_status = #{toStatus}, status_changed_at = #{occurredAt}, "
            + "version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND version = #{version} "
            + "AND current_status = #{fromStatus}")
    int updateStatus(@Param("userId") long userId, @Param("id") long id,
            @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus,
            @Param("version") int version, @Param("occurredAt") LocalDateTime occurredAt);

    @Update("UPDATE applications SET current_status = 'WITHDRAWN', drop_reason = #{reason}, "
            + "status_changed_at = #{occurredAt}, version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND version = #{version} "
            + "AND current_status = #{fromStatus}")
    int withdraw(@Param("userId") long userId, @Param("id") long id,
            @Param("fromStatus") String fromStatus, @Param("version") int version,
            @Param("reason") String reason, @Param("occurredAt") LocalDateTime occurredAt);

    /**
     * 把已撤回的投递重新启用为已投。只允许 WITHDRAWN 记录，
     * 避免把被拒 / 已接受等终态投递改回进行中。
     */
    @Update("UPDATE applications SET current_status = 'APPLIED', drop_reason = NULL, "
            + "status_changed_at = #{occurredAt}, version = version + 1, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId} AND current_status = 'WITHDRAWN'")
    int reopen(@Param("userId") long userId, @Param("id") long id,
            @Param("occurredAt") LocalDateTime occurredAt);

    @Update("UPDATE follow_up_tasks SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND application_id = #{applicationId} "
            + "AND task_type = 'SILENT_7D' AND status = 'PENDING'")
    int cancelSilenceTask(@Param("userId") long userId, @Param("applicationId") long applicationId);

    /** 撤销投递时取消该投递下所有待办，避免继续收到提醒。 */
    @Update("UPDATE follow_up_tasks SET status = 'CANCELED', updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE user_id = #{userId} AND application_id = #{applicationId} AND status = 'PENDING'")
    int cancelPendingByApplication(@Param("userId") long userId, @Param("applicationId") long applicationId);
}
