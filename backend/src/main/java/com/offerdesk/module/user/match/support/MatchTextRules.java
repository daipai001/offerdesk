package com.offerdesk.module.user.match.support;

import com.offerdesk.module.user.job.domain.entity.RequirementEntity;
import com.offerdesk.module.user.job.support.RequirementSupport;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 匹配链路的文本启发式规则：学历档位和工作年限。
 *
 * <p>这些规则直接决定硬门槛，必须可单独测试。学历按“最低可接受档位”解析，
 * 例如「本科及以上，硕士优先」返回本科；年限区间取下界，例如「3-5年」返回 3，
 * 因为岗位要求的是至少 3 年。简历证据侧则使用 {@link #highestDegreeLevel(String)}
 * 取最高学历。</p>
 */
public final class MatchTextRules {

    private static final BigDecimal MAX_YEARS = BigDecimal.valueOf(20);

    private static final Pattern YEAR_RANGE = Pattern.compile(
            "(?<![\\d.])(\\d{1,2}(?:\\.\\d+)?)(?:\\s*[-~—–至到]\\s*|\\s+to\\s+)"
                    + "(\\d{1,2}(?:\\.\\d+)?)\\s*(?:年|years?|yrs?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR_UPPER_BOUND = Pattern.compile(
            "(?<![\\d.])\\d{1,2}(?:\\.\\d+)?\\s*(?:年|years?|yrs?)\\s*(?:以下|以内|及以下)"
                    + "|(?:at most|up to|less than)\\s*\\d{1,2}(?:\\.\\d+)?\\s*(?:years?|yrs?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR_SINGLE = Pattern.compile(
            "(?<![\\d.])(\\d{1,2}(?:\\.\\d+)?)\\s*\\+?\\s*(?:年|years?|yrs?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern YEAR_CN = Pattern.compile(
            "(?<![一二三四五六七八九十\\d])([一二三四五六七八九十]{1,3})\\s*年");
    private static final Pattern YEAR_CN_UPPER = Pattern.compile(
            "(?<![一二三四五六七八九十\\d])[一二三四五六七八九十]{1,3}\\s*年\\s*(?:以下|以内|及以下)");

    private MatchTextRules() {
    }

    /**
     * 岗位要求的最低学历档位：多个学历词并存时取最低档。
     * 返回 0 表示没有识别到学历要求。
     */
    public static int requiredDegreeLevel(String text) {
        return degreeLevel(text, false);
    }

    /**
     * 简历证据的最高学历档位：多个学历词并存时取最高档。
     * 返回 0 表示没有识别到学历。
     */
    public static int highestDegreeLevel(String text) {
        return degreeLevel(text, true);
    }

    /**
     * 解析岗位要求的最低工作年限。
     *
     * <p>区间取下界（3-5年 → 3）；「以下 / 以内 / up to」返回 0，表示没有最低年限；
     * 无法识别返回 null。支持「3年」「3+ years」「三年」，「2020年」不会误识别为 20 年。</p>
     */
    public static BigDecimal requiredYears(String text) {
        String value = text == null ? "" : text;
        if (YEAR_UPPER_BOUND.matcher(value).find() || YEAR_CN_UPPER.matcher(value).find()) {
            return BigDecimal.ZERO;
        }

        BigDecimal result = null;
        String remaining = value;

        Matcher range = YEAR_RANGE.matcher(remaining);
        StringBuffer buffer = new StringBuffer();
        while (range.find()) {
            result = pickYears(result, new BigDecimal(range.group(1)));
            range.appendReplacement(buffer, " ");
        }
        range.appendTail(buffer);
        remaining = buffer.toString();

        Matcher single = YEAR_SINGLE.matcher(remaining);
        while (single.find()) {
            result = pickYears(result, new BigDecimal(single.group(1)));
        }

        Matcher chinese = YEAR_CN.matcher(remaining);
        while (chinese.find()) {
            result = pickYears(result, BigDecimal.valueOf(chineseNumber(chinese.group(1))));
        }
        return result;
    }

    /**
     * 从要求项里挑选真正参与硬门槛的学历要求。
     *
     * <p>规则：只考虑 weight >= 2 的要求；多个候选取学历要求最高的一条。
     * 「硕士优先」这类 weight=1 的要求不进入硬门槛，避免把加分项当成必须项。</p>
     */
    public static RequirementEntity pickHardEducationRequirement(List<RequirementEntity> requirements,
            List<String> educationWords) {
        if (requirements == null || requirements.isEmpty()) {
            return null;
        }
        RequirementEntity best = null;
        int bestLevel = 0;
        for (RequirementEntity item : requirements) {
            if (item == null) {
                continue;
            }
            boolean education = "EDUCATION".equalsIgnoreCase(item.reqType)
                    || containsAny(item.content, educationWords);
            // 只有整条都是“优先/加分”语义时才跳过；fallback 段的 weight=1 学历要求
            // 仍可能是硬要求，不能仅凭 weight 丢弃。
            if (!education || RequirementSupport.isPreferred(item.content)) {
                continue;
            }
            int level = requiredDegreeLevel(item.content);
            if (level > bestLevel) {
                bestLevel = level;
                best = item;
            }
        }
        return best;
    }

    private static boolean containsAny(String text, List<String> words) {
        if (words == null || words.isEmpty()) {
            return false;
        }
        String value = text == null ? "" : text.toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (word != null && !word.isBlank() && value.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal pickYears(BigDecimal current, BigDecimal candidate) {
        if (candidate.signum() <= 0 || candidate.compareTo(MAX_YEARS) > 0) {
            return current;
        }
        return current == null || candidate.compareTo(current) > 0 ? candidate : current;
    }

    private static int degreeLevel(String text, boolean highest) {
        String value = text == null ? "" : text.toLowerCase(Locale.ROOT);
        int level = highest ? 0 : Integer.MAX_VALUE;
        if (containsAny(value, "博士", "phd", "doctorate", "doctoral")) {
            level = pickDegree(level, 4, highest);
        }
        if (containsAny(value, "硕士", "master's", "masters", "master degree", "msc", "master of")) {
            level = pickDegree(level, 3, highest);
        }
        if (containsAny(value, "本科", "学士", "bachelor", "bsc", "undergraduate")) {
            level = pickDegree(level, 2, highest);
        }
        if (containsAny(value, "大专", "专科", "associate degree", "associate's")) {
            level = pickDegree(level, 1, highest);
        }
        return level == Integer.MAX_VALUE ? 0 : level;
    }

    private static int pickDegree(int current, int candidate, boolean highest) {
        return highest ? Math.max(current, candidate) : Math.min(current, candidate);
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static int chineseNumber(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        if ("十".equals(value)) {
            return 10;
        }
        int tenIndex = value.indexOf('十');
        if (tenIndex < 0) {
            return chineseDigit(value.charAt(0));
        }
        int tens = tenIndex == 0 ? 1 : chineseDigit(value.charAt(0));
        int ones = tenIndex + 1 < value.length() ? chineseDigit(value.charAt(tenIndex + 1)) : 0;
        return tens * 10 + ones;
    }

    private static int chineseDigit(char value) {
        return "零一二三四五六七八九".indexOf(value);
    }
}
