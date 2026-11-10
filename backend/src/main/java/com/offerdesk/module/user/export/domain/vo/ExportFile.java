package com.offerdesk.module.user.export.domain.vo;

import org.springframework.core.io.Resource;

/** 导出文件下载响应。 */
public record ExportFile(Resource resource, long size, String fileName, String contentType) {
}
