package com.offerdesk.module.user.application.mapper;

import com.offerdesk.module.user.application.domain.entity.InterviewEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 面试场次 Mapper。同一投递同一轮次用 seq 区分多场面试。
 */
@Mapper
public interface InterviewMapper {

    String COLUMNS = "id, application_id, user_id, round, seq, scheduled_at, completed_at, result, note, "
            + "created_at, updated_at ";

    @Select("SELECT " + COLUMNS + "FROM interviews WHERE user_id = #{userId} "
            + "AND application_id = #{applicationId} ORDER BY scheduled_at ASC, id ASC")
    List<InterviewEntity> listByApplication(@Param("userId") long userId,
            @Param("applicationId") long applicationId);

    @Select("SELECT " + COLUMNS + "FROM interviews WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    InterviewEntity findById(@Param("userId") long userId, @Param("id") long id);

    @Select("SELECT COALESCE(MAX(seq), 0) FROM interviews WHERE user_id = #{userId} "
            + "AND application_id = #{applicationId} AND round = #{round}")
    int maxSeq(@Param("userId") long userId, @Param("applicationId") long applicationId,
            @Param("round") String round);

    @Insert("INSERT INTO interviews (application_id, user_id, round, seq, scheduled_at, result, note) "
            + "VALUES (#{applicationId}, #{userId}, #{round}, #{seq}, #{scheduledAt}, #{result}, #{note})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(InterviewEntity interview);

    @Update("UPDATE interviews SET scheduled_at = #{scheduledAt}, completed_at = #{completedAt}, "
            + "result = #{result}, note = #{note}, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND user_id = #{userId}")
    int update(InterviewEntity interview);

    @org.apache.ibatis.annotations.Delete("DELETE FROM interviews WHERE id = #{id} AND user_id = #{userId}")
    int delete(@Param("userId") long userId, @Param("id") long id);
}
