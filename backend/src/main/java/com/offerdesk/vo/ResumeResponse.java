package com.offerdesk.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 能力库首页数据。同时兼容接口文档的 version 字段和 OpenAPI 的 versions/default_version_id。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResumeResponse(
        ResumeVersionVO version,
        List<ResumeItemVO> items,
        List<ResumeVersionVO> versions,
        String defaultVersionId) {
}
