package com.offerdesk.module.user.application.domain.vo;

/**
 * 投递阶段投影：application_id + status，用于计算漏斗最高阶段。
 */
public class ApplicationStageVO {

    public Long applicationId;
    public String status;
}
