package com.offerdesk.module.user.career.mapper;

import com.offerdesk.module.user.career.domain.entity.CareerEventEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;

/** 职业方向事件写入与保留清理。 */
@Mapper
public interface CareerEventMapper {

    @Insert("INSERT INTO career_events (user_id, event_type, direction_code, job_id, source) "
            + "VALUES (#{userId}, #{eventType}, #{directionCode,jdbcType=VARCHAR}, "
            + "#{jobId,jdbcType=BIGINT}, #{source})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(CareerEventEntity event);

    @Delete("DELETE FROM career_events WHERE created_at < #{cutoff} ORDER BY id LIMIT #{limit}")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);
}
