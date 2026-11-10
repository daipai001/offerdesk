package com.offerdesk.module.user.resume.domain.vo;

/**
 * 删除能力条目的结果。删除为软删，历史简历版本和报告快照不受影响。
 */
public record ResumeDeleteResponse(boolean deleted) {
}
