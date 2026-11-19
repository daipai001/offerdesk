package com.offerdesk.module.admin.rules.controller;

import com.offerdesk.module.admin.rules.domain.dto.RuleDraftCreateRequest;
import com.offerdesk.module.admin.rules.domain.dto.RuleDraftUpdateRequest;
import com.offerdesk.module.admin.auth.security.AdminPermission;
import com.offerdesk.module.admin.rules.service.AdminRuleService;
import com.offerdesk.module.admin.rules.domain.vo.RuleDiffVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionDetailVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionPageVO;
import com.offerdesk.module.admin.rules.domain.vo.RuleVersionVO;
import com.offerdesk.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.offerdesk.module.admin.auth.security.AdminPermissions;
/**
 * 管理端规则与词典接口（契约 tag: admin-rules）。
 *
 * <p>读要 rule.read；创建草稿要 rule.write；发布要 rule.publish；回滚要 rule.rollback。
 * 回滚不会修改历史版本，而是复制目标版本生成新的发布版本。
 */
@RestController
@RequestMapping("/admin/rules")
public class AdminRuleController {

    private final AdminRuleService adminRuleService;

    public AdminRuleController(AdminRuleService adminRuleService) {
        this.adminRuleService = adminRuleService;
    }

    @GetMapping
    @AdminPermission(AdminPermissions.RULE_READ)
    public ApiResponse<RuleVersionPageVO> list(@RequestParam(value = "type", required = false) String type) {
        return ApiResponse.ok(adminRuleService.list(type));
    }

    @PostMapping("/versions")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminPermission(AdminPermissions.RULE_WRITE)
    public ApiResponse<RuleVersionVO> createDraft(@Valid @RequestBody RuleDraftCreateRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminRuleService.createDraft(request, httpRequest.getRemoteAddr()));
    }

    @GetMapping("/versions/{id}")
    @AdminPermission(AdminPermissions.RULE_READ)
    public ApiResponse<RuleVersionDetailVO> detail(@PathVariable("id") long id) {
        return ApiResponse.ok(adminRuleService.detail(id));
    }

    @GetMapping("/versions/{id}/diff")
    @AdminPermission(AdminPermissions.RULE_READ)
    public ApiResponse<RuleDiffVO> diff(@PathVariable("id") long id) {
        return ApiResponse.ok(adminRuleService.diff(id));
    }

    /** 编辑草稿：整份快照覆盖替换（前端行级编辑，后端整体校验）；只允许 DRAFT。 */
    @PatchMapping("/versions/{id}")
    @AdminPermission(AdminPermissions.RULE_WRITE)
    public ApiResponse<RuleVersionVO> updateDraft(@PathVariable("id") long id,
            @Valid @RequestBody RuleDraftUpdateRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminRuleService.updateDraft(id, request, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/versions/{id}/publish")
    @AdminPermission(AdminPermissions.RULE_PUBLISH)
    public ApiResponse<RuleVersionVO> publish(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminRuleService.publish(id, httpRequest.getRemoteAddr()));
    }

    @PostMapping("/versions/{id}/rollback")
    @AdminPermission(AdminPermissions.RULE_ROLLBACK)
    public ApiResponse<RuleVersionVO> rollback(@PathVariable("id") long id,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(adminRuleService.rollback(id, httpRequest.getRemoteAddr()));
    }
}