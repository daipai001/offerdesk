package com.offerdesk.module.user.application.mapper;

import com.offerdesk.module.user.application.domain.entity.ReviewEntity;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 面试复盘 Mapper。复盘只追加，不修改历史。
 */
@Mapper
public interface ReviewMapper {

    String COLUMNS = "id, application_id, user_id, round, raw_text, summary, created_at ";

    @Select("SELECT " + COLUMNS + "FROM reviews WHERE user_id = #{userId} "
            + "AND application_id = #{applicationId} ORDER BY created_at DESC, id DESC")
    List<ReviewEntity> listByApplication(@Param("userId") long userId,
            @Param("applicationId") long applicationId);

    @Insert("INSERT INTO reviews (application_id, user_id, round, raw_text, summary) "
            + "VALUES (#{applicationId}, #{userId}, #{round}, #{rawText}, #{summary})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ReviewEntity review);

    @Select("SELECT " + COLUMNS + "FROM reviews WHERE id = #{id} AND user_id = #{userId} LIMIT 1")
    ReviewEntity findById(@Param("userId") long userId, @Param("id") long id);

    @org.apache.ibatis.annotations.Update("UPDATE reviews SET round = #{round}, raw_text = #{rawText} "
            + "WHERE id = #{id} AND user_id = #{userId}")
    int update(ReviewEntity review);

    @org.apache.ibatis.annotations.Delete("DELETE FROM reviews WHERE id = #{id} AND user_id = #{userId}")
    int delete(@Param("userId") long userId, @Param("id") long id);
}
