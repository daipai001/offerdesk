package com.offerdesk.module.user.job.support;

import java.util.List;
import java.util.Locale;

/**
 * 岗位要求项的展示与计分辅助规则。
 *
 * <p>“学习能力、自驱、沟通、业务理解”等软性要求通常只能靠自述，简历里很容易写得
 * 很漂亮但无法验证。它们仍会展示和判断，但计分时只按最低权重 1 处理，避免这类
 * 主观描述占据过高比重。</p>
 */
public final class RequirementSupport {

    /** 软性要求（沟通、自驱等）的识别词；运营可通过配置调整权重，词表仍作为兜底。 */
    private static final List<String> SOFT_WORDS = List.of(
            "学习能力", "自学能力", "快速学习", "自驱", "自我驱动", "热情", "好奇心", "沟通",
            "协作", "团队合作", "团队协作", "责任心", "抗压", "业务需求", "业务理解",
            "逻辑思维", "表达能力", "主动性", "执行力", "价值观", "认同", "导师");

    /** 岗位要求里的“任一/至少一门”语义，用于把多能力要求按 OR 而不是 AND 计算。 */
    private static final List<String> ALTERNATIVE_WORDS = List.of(
            "或", "至少一门", "至少一种", "任选", "之一");

    private RequirementSupport() {
    }

    public static boolean isAlternative(String content) {
        String text = content == null ? "" : content;
        return ALTERNATIVE_WORDS.stream().anyMatch(text::contains);
    }

    /** 是否属于软性/主观要求：直接看内容里的自述型关键词，不依赖解析出的类型。 */
    public static boolean isSoft(String content) {
        String text = content == null ? "" : content.toLowerCase(Locale.ROOT);
        return SOFT_WORDS.stream().anyMatch(text::contains);
    }

    /** 计分权重：软性要求按配置的软性权重，其余沿用解析出的 1/3 权重。 */
    public static int scoringWeight(String content, Integer storedWeight) {
        return scoringWeight(content, storedWeight, 1);
    }

    public static int scoringWeight(String content, Integer storedWeight, int softWeight) {
        if (isSoft(content)) {
            return Math.max(1, softWeight);
        }
        return storedWeight == null || storedWeight < 1 ? 1 : storedWeight;
    }
}
