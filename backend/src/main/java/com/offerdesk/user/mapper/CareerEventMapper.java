package com.offerdesk.user.mapper;

import com.offerdesk.user.entity.CareerEventEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

/** 职业方向事件写入。 */
@Mapper
public interface CareerEventMapper {

    @Insert("INSERT INTO career_events (user_id, event_type, direction_code, job_id, source) "
            + "VALUES (#{userId}, #{eventType}, #{directionCode,jdbcType=VARCHAR}, "
            + "#{jobId,jdbcType=BIGINT}, #{source})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(CareerEventEntity event);
}
