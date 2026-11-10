package com.offerdesk.module.admin.audit.domain.vo;

/** 管理端审计 CSV 导出文件。 */
public record CsvFile(String fileName, byte[] content) {
}
