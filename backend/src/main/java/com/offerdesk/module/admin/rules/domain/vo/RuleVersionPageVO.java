package com.offerdesk.module.admin.rules.domain.vo;

import java.util.List;

/**
 * 规则版本分页出参（契约 RuleVersionPage；契约无游标，这里返回全量 + total）。
 */
public record RuleVersionPageVO(List<RuleVersionVO> items, long total) {
}