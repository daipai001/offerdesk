package com.offerdesk.module.user.job.support;

import java.util.Locale;

/**
 * 地区文本归一化：页面展示保存「省 市 区」，匹配时只取城市。
 *
 * <p>兼容历史数据：只有城市名、带「市」后缀、带省市区完整名称都能归一。
 * 例如「广东省 广州市 天河区」「广东省广州市天河区」「广州市」「广州」都返回「广州」。
 */
public final class CitySupport {

    private CitySupport() {
    }

    /** 从省/市/区文本中提取城市并归一化；无法识别时回退到原文本。 */
    public static String cityOf(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return "";
        }
        String city = cityFromParts(split(text));
        if (city.isEmpty()) {
            // 兼容「广东省广州市天河区」这种没有空格的写法。
            String spaced = text.replaceAll("([省市区])", "$1 ")
                    .replaceAll("[/·,，、>\\-]+", " ");
            city = cityFromParts(spaced.trim().split("\\s+"));
        }
        if (city.isEmpty()) {
            city = text;
        }
        return city.replace("市", "").replace(" ", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String[] split(String text) {
        return text.split("[\\s/·,，、>\\-]+");
    }

    private static String cityFromParts(String[] parts) {
        for (String part : parts) {
            if (part.endsWith("市")) {
                return part;
            }
        }
        for (int i = 1; i < parts.length; i++) {
            String part = parts[i];
            if (part.length() > 1 && !"区".equals(part) && !"市".equals(part) && !"省".equals(part)) {
                return part;
            }
        }
        return "";
    }
}
