package com.offerdesk.admin.vo;

import java.util.List;

/** 管理端岗位标题簇列表。 */
public record CareerClusterPageVO(List<CareerClusterVO> items, long total) {
}
