package com.offerdesk.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 岗位族映射：把用户输入的「后端 / 数据 / 产品」等自由文本归一到系统枚举。
 */
@Component
public class JobFamilySupport {

    private static final Map<String, List<String>> ALIASES = Map.of(
            "TECH", List.of("技术", "研发", "开发", "后端", "前端", "全栈", "测试", "运维",
                    "客户端", "安卓", "android", "ios", "架构"),
            "DATA", List.of("数据", "数据分析", "数据开发", "算法", "机器学习", "ai"),
            "PRODUCT", List.of("产品", "产品经理"),
            "DESIGN", List.of("设计", "ui", "ux", "交互", "视觉"),
            "OPERATION", List.of("运营", "用户运营", "内容运营"),
            "SALES", List.of("销售", "市场", "商务", "客户"),
            "OTHER", List.of("其他"));

    /** 枚举转中文名。 */
    public String textOf(String family) {
        if (family == null) {
            return "其他";
        }
        return switch (family) {
            case "TECH" -> "技术";
            case "DATA" -> "数据";
            case "PRODUCT" -> "产品";
            case "DESIGN" -> "设计";
            case "OPERATION" -> "运营";
            case "SALES" -> "销售/市场";
            default -> "其他";
        };
    }

    /** 自由文本转岗位族枚举；无法识别时返回 null。 */
    public String resolve(String target) {
        if (target == null || target.isBlank()) {
            return null;
        }
        String value = target.trim().toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<String>> entry : ALIASES.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(value)) {
                return entry.getKey();
            }
            for (String alias : entry.getValue()) {
                if (value.contains(alias)) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /** 岗位族是否命中任一目标（支持自由文本）。 */
    public boolean matches(String jobFamily, List<String> targets) {
        if (jobFamily == null || targets == null || targets.isEmpty()) {
            return false;
        }
        for (String target : targets) {
            String code = resolve(target);
            if (code != null && code.equals(jobFamily)) {
                return true;
            }
        }
        return false;
    }
}
