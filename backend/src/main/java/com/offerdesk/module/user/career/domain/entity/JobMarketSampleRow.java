package com.offerdesk.module.user.career.domain.entity;

/**
 * 公共岗位样本的写入参数。公共表不保存 user_id、岗位 ID 或原始 JD。
 */
public class JobMarketSampleRow {

    public Long id;
    public Long clusterId;
    public String sourceHash;
    public String normalizedTitle;
    public String company;
    public String city;
    public String salaryRange;
    public String familyCode;
    public String directionCode;
    public String seniority;
}
