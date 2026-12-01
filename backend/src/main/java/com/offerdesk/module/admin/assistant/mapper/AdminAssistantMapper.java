package com.offerdesk.module.admin.assistant.mapper;

import com.offerdesk.module.admin.assistant.domain.entity.AssistantMatchRowEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * AI 助手专用只读查询。
 *
 * <p>与 AdminMatchMapper 分开，是为了把“允许进入模型上下文的列”显式收敛到这一条 SQL：
 * 不查用户信息、简历版本、items 和画像快照。</p>
 */
@Mapper
public interface AdminAssistantMapper {

    @Select("SELECT r.id, j.title AS job_title, r.score, r.raw_score, r.capped, r.cap_score, "
            + "r.cap_reason, r.coverage_ratio, r.gate_score, JSON_LENGTH(r.items) AS evidence_count, "
            + "r.engine, r.review_status, r.created_at, r.gaps, r.input_snapshot "
            + "FROM match_reports r LEFT JOIN jobs j ON j.id = r.job_id "
            + "WHERE r.id = #{id}")
    AssistantMatchRowEntity findMatchContext(@Param("id") long id);
}
