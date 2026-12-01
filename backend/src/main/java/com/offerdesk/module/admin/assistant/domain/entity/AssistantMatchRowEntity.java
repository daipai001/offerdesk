package com.offerdesk.module.admin.assistant.domain.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 助手读取匹配报告的行，只包含评分元数据与可脱敏的规则摘要。
 *
 * <p>刻意不查用户昵称、用户 ID、简历版本、items 和 input_snapshot 的画像段落。
 * gaps 与 gate_items 会在 Service 里二次脱敏、截断后才进入模型上下文。</p>
 */
public class AssistantMatchRowEntity {

    public long id;
    public String jobTitle;
    public Integer score;
    public Integer rawScore;
    public Boolean capped;
    public Integer capScore;
    public String capReason;
    public BigDecimal coverageRatio;
    public BigDecimal gateScore;
    public Integer evidenceCount;
    public String engine;
    public String reviewStatus;
    public LocalDateTime createdAt;
    public String gaps;
    public String inputSnapshot;
}
