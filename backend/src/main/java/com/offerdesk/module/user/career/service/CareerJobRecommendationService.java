package com.offerdesk.module.user.career.service;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import com.offerdesk.module.user.career.domain.vo.CareerDirectionMatchVO;
import com.offerdesk.module.user.career.domain.vo.CareerGapVO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 把用户岗位池里的岗位转成可执行的推荐标签。
 *
 * <p>标签只描述“下一步该做什么”，不重新计算匹配分：
 * 已有报告高分 → 可直接投；缺证据 → 补一条证据后投；没有报告 → 先生成报告；
 * 分数低或方向未验证 → 先验证方向；未解析 → 先完成解析。
 */
@Service
public class CareerJobRecommendationService {

    public Map<String, JobRecommendation> recommend(List<JobEntity> jobs,
            CareerDirectionMatchVO direction) {
        Map<String, JobRecommendation> result = new LinkedHashMap<>();
        for (JobEntity job : jobs) {
            result.put(Long.toString(job.id), recommend(job, direction));
        }
        return result;
    }

    public JobRecommendation recommend(JobEntity job, CareerDirectionMatchVO direction) {
        if (!"PARSED".equals(job.parseStatus)) {
            return new JobRecommendation("PARSE_FIRST", "先完成解析",
                    "岗位解析完成后才能生成匹配报告", List.of());
        }
        int score = job.matchScore == null ? -1 : job.matchScore;
        List<String> gaps = direction == null ? List.of()
                : direction.gaps().stream().limit(2).map(CareerGapVO::name).toList();
        String gapText = gaps.isEmpty() ? "" : "「" + gaps.get(0) + "」";
        boolean coreCovered = direction != null && direction.coreTotal() > 0
                && direction.coreCovered() >= direction.coreTotal();

        if (score >= 75) {
            return new JobRecommendation("DIRECT", "可直接投",
                    "最近匹配 " + score + " 分，方向核心能力已覆盖 "
                            + (direction == null ? 0 : direction.coreCovered()) + "/"
                            + (direction == null ? 0 : direction.coreTotal()), gaps);
        }
        if (score >= 0) {
            if (score >= 60 && gaps.isEmpty()) {
                return new JobRecommendation("DIRECT", "可直接投",
                        "最近匹配 " + score + " 分，方向没有明显核心缺口", gaps);
            }
            if (score >= 60) {
                return new JobRecommendation("NEED_EVIDENCE", "补一条证据后投",
                        "最近匹配 " + score + " 分，方向还缺" + gapText + "证据", gaps);
            }
            return new JobRecommendation("VERIFY", "先验证方向",
                    "最近匹配 " + score + " 分，先投递或生成报告验证方向", gaps);
        }
        if (coreCovered) {
            return new JobRecommendation("NEED_REPORT", "可生成报告后投",
                    "方向核心能力已覆盖，但还没有匹配报告", gaps);
        }
        if (!gaps.isEmpty()) {
            return new JobRecommendation("NEED_EVIDENCE", "补一条证据后投",
                    "方向还缺" + gapText + "证据，补上后再投更稳", gaps);
        }
        return new JobRecommendation("NEED_REPORT", "可生成报告后投",
                "还没有匹配报告，先生成报告再决定是否投递", gaps);
    }

    public record JobRecommendation(String label, String text, String reason, List<String> gaps) {
    }
}
