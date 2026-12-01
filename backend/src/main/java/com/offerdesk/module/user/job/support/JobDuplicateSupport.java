package com.offerdesk.module.user.job.support;

import com.offerdesk.module.user.job.domain.entity.JobEntity;
import java.util.List;
import java.util.Locale;

/**
 * 岗位模糊判重：完全相同的 JD 仍由 dedupe_hash 拦截；这里处理链接/截图/轻微编辑后的重复岗位。
 *
 * <p>只做保守判断：公司归一后高度相似，且岗位标题高度相似、城市一致或为空。宁可漏判，
 * 不把不同岗位误合并。</p>
 */
public final class JobDuplicateSupport {

    private static final List<String> COMPANY_SUFFIXES = List.of(
            "有限责任公司", "有限公司", "股份有限公司", "科技集团", "集团有限公司", "集团", "公司",
            "co.,ltd", "co.ltd", "corporation", "technologies", "technology", "limited", "ltd", "inc", "llc", "corp", "group");
    private static final List<String> TITLE_NOISE = List.of(
            "招聘", "岗位", "职位", "高级", "资深", "初级", "中级", "急聘", "全职", "兼职");

    private JobDuplicateSupport() {
    }

    public static Long findDuplicate(List<JobEntity> candidates, String company, String title, String city) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        String companyNorm = normalizeCompany(company);
        String titleNorm = normalizeTitle(title);
        String cityNorm = normalizeCity(city);
        if (titleNorm.isEmpty()) {
            return null;
        }
        for (JobEntity candidate : candidates) {
            String candidateCompany = normalizeCompany(candidate.company);
            String candidateTitle = normalizeTitle(candidate.title);
            if (candidateTitle.isEmpty()) {
                continue;
            }
            boolean companyMatch = companyNorm.length() >= 2 && candidateCompany.length() >= 2
                    && similarity(companyNorm, candidateCompany) >= 0.80;
            boolean titleMatch = similarity(titleNorm, candidateTitle) >= 0.78;
            boolean cityMatch = cityNorm.isEmpty()
                    || normalizeCity(candidate.city).isEmpty()
                    || cityNorm.equals(normalizeCity(candidate.city));
            if (companyMatch && titleMatch && cityMatch) {
                return candidate.id;
            }
        }
        return null;
    }

    static String normalizeCompany(String value) {
        String text = normalize(value);
        for (String suffix : COMPANY_SUFFIXES) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
            }
        }
        return text;
    }

    static String normalizeTitle(String value) {
        String text = normalize(value);
        for (String noise : TITLE_NOISE) {
            text = text.replace(noise, "");
        }
        return text;
    }

    static String normalizeCity(String value) {
        return normalize(value).replace("市", "");
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Punct}，。、；：！？·（）【】《》]", "");
    }

    /** 字符 bigram Jaccard 相似度；短标题退化为逐字符比较。 */
    static double similarity(String left, String right) {
        if (left.equals(right)) {
            return 1.0;
        }
        if (left.length() < 2 || right.length() < 2) {
            return 0.0;
        }
        List<String> a = bigrams(left);
        List<String> b = bigrams(right);
        int intersection = 0;
        for (String gram : a) {
            if (b.remove(gram)) {
                intersection++;
            }
        }
        int union = a.size() + b.size();
        return union == 0 ? 0.0 : (double) intersection / union;
    }

    private static List<String> bigrams(String value) {
        java.util.ArrayList<String> grams = new java.util.ArrayList<>();
        for (int i = 0; i < value.length() - 1; i++) {
            grams.add(value.substring(i, i + 2));
        }
        return grams;
    }
}
