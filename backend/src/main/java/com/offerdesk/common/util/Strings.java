package com.offerdesk.common.util;

/**
 * 小字符串工具。只放跨模块、语义明确的通用方法，避免把业务规则塞进来。
 */
public final class Strings {

    private Strings() {
    }

    /** 去首尾空白；空白串统一视为 null，便于 Mapper 动态 SQL 判断。 */
    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** null 安全返回空串。 */
    public static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** 按字符数截断，不追加省略号；max 小于 0 时返回空串。 */
    public static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return max <= 0 ? "" : value.substring(0, max);
    }

    /** 按字符数截断并追加省略号，结果长度不超过 max。 */
    public static String truncateEllipsis(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        if (max <= 0) {
            return "";
        }
        if (max == 1) {
            return "…";
        }
        return value.substring(0, max - 1) + "…";
    }
}
