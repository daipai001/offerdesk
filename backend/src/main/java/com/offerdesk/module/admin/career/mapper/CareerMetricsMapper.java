package com.offerdesk.module.admin.career.mapper;

import com.offerdesk.module.admin.career.domain.entity.CareerEventCountRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDailyRow;
import com.offerdesk.module.admin.career.domain.entity.CareerEventDirectionRow;
import com.offerdesk.module.admin.career.domain.entity.CareerFeedbackCountRow;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 职业方向漏斗统计。 */
@Mapper
public interface CareerMetricsMapper {

    @Select("SELECT event_type, COUNT(*) AS total, COUNT(DISTINCT user_id) AS users "
            + "FROM career_events WHERE created_at >= #{since} GROUP BY event_type")
    List<CareerEventCountRow> countEvents(@Param("since") LocalDateTime since);

    @Select("SELECT direction_code, event_type, COUNT(*) AS total, COUNT(DISTINCT user_id) AS users "
            + "FROM career_events WHERE created_at >= #{since} AND direction_code IS NOT NULL "
            + "GROUP BY direction_code, event_type")
    List<CareerEventDirectionRow> countByDirection(@Param("since") LocalDateTime since);

    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS day_key, event_type, COUNT(*) AS total "
            + "FROM career_events WHERE created_at >= #{since} "
            + "GROUP BY day_key, event_type ORDER BY day_key ASC")
    List<CareerEventDailyRow> daily(@Param("since") LocalDateTime since);

    @Select("SELECT direction_code, COUNT(*) AS total FROM career_direction_feedback "
            + "WHERE updated_at >= #{since} GROUP BY direction_code")
    List<CareerFeedbackCountRow> countFeedback(@Param("since") LocalDateTime since);
}
