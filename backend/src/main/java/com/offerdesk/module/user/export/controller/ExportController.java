package com.offerdesk.module.user.export.controller;

import com.offerdesk.common.api.ApiResponse;
import com.offerdesk.module.user.export.domain.dto.ExportRequest;
import com.offerdesk.module.user.export.service.ExportService;
import com.offerdesk.module.user.export.domain.vo.ExportListResponse;
import com.offerdesk.module.user.export.domain.vo.ExportTaskVO;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.offerdesk.module.user.export.domain.vo.ExportFile;

/**
 * 数据导出接口：创建任务、历史列表、任务详情与文件下载。
 */
@RestController
@RequestMapping("/api/v1/exports")
@SecurityRequirement(name = "bearerAuth")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<ExportTaskVO> create(@Valid @RequestBody ExportRequest request) {
        return ApiResponse.ok(exportService.create(request));
    }

    @GetMapping
    public ApiResponse<ExportListResponse> list() {
        return ApiResponse.ok(exportService.list());
    }

    @GetMapping("/{id}")
    public ApiResponse<ExportTaskVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(exportService.get(id));
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable("id") long id) {
        ExportFile file = exportService.download(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + file.fileName() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.size())
                .body(file.resource());
    }
}
