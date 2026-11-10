package com.offerdesk.module.admin.requests.domain.vo;

import java.util.List;

/**
 * 删除工单分页出参（契约 DeletionPage）。
 */
public record DeletionPageVO(List<DeletionRequestVO> items, String nextCursor, long total) {
}