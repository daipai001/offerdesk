package com.offerdesk.module.user.job.support;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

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

    /** 出现这些并列词时，“或”只覆盖其中一部分，不能把整条要求直接判满分。 */
    private static final List<String> CONJUNCTION_WORDS = List.of(
            "且", "同时", "并且", "并需", "以及", "还需", "还要求", "并要求", "；", ";");

    /** 按逗号、分号、句号、换行和并列连词切子句；避免一个“沟通”把整条技术要降权。 */
    private static final Pattern CLAUSE_SPLIT =
            Pattern.compile("[，,；;。\\n]|并且|同时|以及|且");

    private RequirementSupport() {
    }

    public static boolean isAlternative(String content) {
        String text = content == null ? "" : content;
        return ALTERNATIVE_WORDS.stream().anyMatch(text::contains);
    }

    /** 是否同时包含“且/同时/以及”等并列语义，用于避免 OR 规则误判整条要求。 */
    public static boolean hasConjunction(String content) {
        String text = content == null ? "" : content;
        return CONJUNCTION_WORDS.stream().anyMatch(text::contains);
    }

    /**
     * 是否属于软性 / 主观要求。
     *
     * <p>按子句判断：只有每个子句都是软性描述时才降权。
     * 「熟悉 Java，具备良好的沟通能力」仍然保留技术要求的权重。</p>
     */
    public static boolean isSoft(String content) {
        String value = content == null ? "" : content;
        boolean hasClause = false;
        for (String clause : CLAUSE_SPLIT.split(value, -1)) {
            String text = clause.trim().toLowerCase(Locale.ROOT);
            if (text.isEmpty()) {
                continue;
            }
            hasClause = true;
            if (!containsSoftWord(text)) {
                return false;
            }
        }
        return hasClause;
    }

    private static boolean containsSoftWord(String text) {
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
