package com.offerdesk.module.admin.career.domain.vo;

/** 公共岗位能力库回填结果。 */
public record CareerRebuildVO(int scanned, int ingested, int skipped, int failed,
        int clusters, int samples) {
}
