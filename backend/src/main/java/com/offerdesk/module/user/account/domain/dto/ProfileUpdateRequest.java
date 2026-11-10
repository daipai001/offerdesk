package com.offerdesk.module.user.account.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
/**
 * 完善资料请求。昵称必填，城市可选，用于匹配报告的城市硬门槛。
 */
public record ProfileUpdateRequest(
        @NotBlank(message = "昵称不能为空")
        @Size(max = 32, message = "昵称不能超过 32 个字符") String nickname,

        @Size(max = 64, message = "城市不能超过 64 个字符") String city,

        /** 微信资料授权返回的头像 URL；为空时不修改本地头像。 */
        @Size(max = 512, message = "头像地址不能超过 512 个字符") String avatarUrl) {
}
