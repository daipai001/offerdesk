package com.offerdesk.module.user.export.service;

import com.offerdesk.module.user.export.domain.dto.ExportRequest;
import com.offerdesk.module.user.export.domain.vo.ExportFile;
import com.offerdesk.module.user.export.domain.vo.ExportListResponse;
import com.offerdesk.module.user.export.domain.vo.ExportTaskVO;

public interface ExportService {

    ExportTaskVO create(ExportRequest request);
    void generate(long userId, long taskId, String scope, String format);
    ExportListResponse list();
    ExportTaskVO get(long exportId);
    ExportFile download(long exportId);
}
