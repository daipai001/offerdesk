package com.offerdesk.module.user.application.domain.vo;

/**
 * 投递状态计数。MyBatis 结果映射需要可变字段，因此这里用普通类而不是 record。
 */
public class StatusCountVO {

    public String status;
    public long total;
}
