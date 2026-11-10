package com.offerdesk.module.user.career.mapper;

import com.offerdesk.module.user.career.domain.entity.CareerDirectionFeedbackEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 用户方向反馈读写。反馈只能由当前用户访问，不进入公共库。 */
@Mapper
public interface CareerFeedbackMapper {

    String COLUMNS = "id, user_id, direction_code, feedback, note, updated_at ";

    @Select("SELECT " + COLUMNS + "FROM career_direction_feedback WHERE user_id = #{userId} "
            + "ORDER BY updated_at DESC, id DESC")
    List<CareerDirectionFeedbackEntity> listByUser(@Param("userId") long userId);

    @Insert("INSERT INTO career_direction_feedback (user_id, direction_code, feedback, note) "
            + "VALUES (#{userId}, #{directionCode}, #{feedback}, #{note}) "
            + "ON DUPLICATE KEY UPDATE feedback = VALUES(feedback), note = VALUES(note), "
            + "updated_at = CURRENT_TIMESTAMP(3)")
    int upsert(CareerDirectionFeedbackEntity feedback);
}
