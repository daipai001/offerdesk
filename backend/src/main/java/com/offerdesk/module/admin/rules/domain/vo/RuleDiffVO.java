package com.offerdesk.module.admin.rules.domain.vo;

import java.util.List;

/**
 * 规则版本 diff（契约 RuleDiff，扩展 modified）。
 *
 * <p>added / removed 为新增与移除的规则条目展示文本；
 * modified 为同键但内容变化的条目（契约未定义，向后兼容新增），例如
 * {@code 互联网（keywords: 前端,小程序 → 前端,Vue）}。
 */
public record RuleDiffVO(List<String> added, List<String> removed, List<String> modified) {
}
