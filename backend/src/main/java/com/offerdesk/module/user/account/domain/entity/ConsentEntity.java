package com.offerdesk.module.user.account.domain.entity;

/**
 * notification_consents 的读取视图，只关心当前微信授权状态与剩余额度。
 */
public class ConsentEntity {

    public String status;
    public Integer quota;
}
