package com.offerdesk.user.vo;

import java.util.List;

/**
 * 投递时间线列表，前端按 occurredAt 正序渲染。
 */
public record ApplicationEventListResponse(List<ApplicationEventVO> items) {
}
