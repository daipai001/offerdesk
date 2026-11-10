package com.offerdesk.module.user.account.domain.vo;

import com.offerdesk.module.user.account.domain.entity.UserEntity;

/**
 * 对外用户摘要，只暴露展示所需字段，不包含 openid 等敏感标识。
 */
public record UserSummary(String id, String nickname, String avatarUrl, String status) {

    /** 从数据库实体转换为对外摘要，id 统一转字符串避免前端精度问题。 */
    public static UserSummary from(UserEntity user) {
        return new UserSummary(Long.toString(user.id), user.nickname, user.avatarUrl, user.status);
    }
}
