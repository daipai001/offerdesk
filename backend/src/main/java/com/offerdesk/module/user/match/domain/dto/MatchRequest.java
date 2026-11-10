package com.offerdesk.module.user.match.domain.dto;

/**
 * 生成匹配报告请求。resume_version_id 为空时使用当前默认简历版本；
 * 当前只支持 RULE / AUTO，LLM 引擎留到后续接入。
 */
public record MatchRequest(String resumeVersionId, String engine) {
}
