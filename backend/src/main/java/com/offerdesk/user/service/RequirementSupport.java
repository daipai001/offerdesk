package com.offerdesk.user.service;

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

    private static final List<String> SOFT_WORDS = List.of(
            "学习能力", "自学能力", "快速学习", "自驱", "自我驱动", "热情", "好奇心", "沟通",
            "协作", "团队合作", "团队协作", "责任心", "抗压", "业务需求", "业务理解",
            "逻辑思维", "表达能力", "主动性", "执行力", "价值观", "认同", "导师");

    private RequirementSupport() {
    }

    /** 是否属于软性/主观要求：直接看内容里的自述型关键词，不依赖解析出的类型。 */
    public static boolean isSoft(String content) {
        String text = content == null ? "" : content.toLowerCase(Locale.ROOT);
        return SOFT_WORDS.stream().anyMatch(text::contains);
    }

    /** 计分权重：软性要求固定为 1，其余沿用解析出的 1/3 权重。 */
    public static int scoringWeight(String content, Integer storedWeight) {
        if (isSoft(content)) {
            return 1;
        }
        return storedWeight == null || storedWeight < 1 ? 1 : storedWeight;
    }
}
