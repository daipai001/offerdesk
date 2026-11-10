package com.offerdesk.module.user.match.mapper;

import com.offerdesk.module.user.match.domain.entity.AiAnalysisEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * AI 分析结果 Mapper。报告是只读快照，AI 结论单独存放，不修改报告分数。
 */
@Mapper
public interface AiAnalysisMapper {

    String COLUMNS = "id, user_id, report_id, kind, content, model, created_at ";

    @Select("SELECT " + COLUMNS + "FROM ai_analyses WHERE user_id = #{userId} "
            + "AND report_id = #{reportId} AND kind = #{kind} LIMIT 1")
    AiAnalysisEntity find(@Param("userId") long userId, @Param("reportId") long reportId,
            @Param("kind") String kind);

    @Insert("INSERT INTO ai_analyses (user_id, report_id, kind, content, model) "
            + "VALUES (#{userId}, #{reportId}, #{kind}, #{content}, #{model}) "
            + "ON DUPLICATE KEY UPDATE content = VALUES(content), model = VALUES(model), "
            + "created_at = CURRENT_TIMESTAMP(3)")
    int upsert(AiAnalysisEntity entity);
}
