package com.offerdesk.vo;

/**
 * 当前用户资料与首页计数。「我的」页和今日页都复用这份数据。
 */
public record MeResponse(String id, String nickname, String avatarUrl, String city,
        boolean desensitizeBeforeParse, String agreementVersion, Notice notice, Counts counts) {

    /** wechat 为通知授权状态；quotaLeft 为外部解析剩余额度。 */
    public record Notice(String wechat, int quotaLeft) {
    }

    /** 用户维度的基础计数，避免前端多次请求；resumeItems 用于新手引导。 */
    public record Counts(long jobs, long applications, long tasksToday, long resumeItems) {
    }
}
