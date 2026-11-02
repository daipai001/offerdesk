package com.offerdesk.admin.vo;

import com.offerdesk.user.vo.CareerCapabilitySet;
import java.util.List;

/** 管理端岗位标题簇详情：基础统计 + 按层级兜底后的能力标签 + 去标识化样本。 */
public record CareerClusterDetailVO(CareerClusterVO cluster, CareerCapabilitySet capabilities,
        List<CareerSampleVO> samples) {
}
