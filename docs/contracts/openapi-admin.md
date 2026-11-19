# OfferDesk 管理端接口契约快照

本文件由 `docs/tools/export-api-contract.ps1` 从运行中的 SpringDoc 导出，是当前实现的机器可校验视图。
接口或字段变更后重新运行脚本即可刷新；面向人的逐接口说明见 `docs/OfferDesk-接口文档-*.docx`。

## 接口清单（61 个路径）

| 方法 | 路径 | 模块 | operationId |
| --- | --- | --- | --- |
| GET | /admin/admins | admin-admins-controller | list_6 |
| POST | /admin/admins | admin-admins-controller | create |
| DELETE | /admin/admins/{id} | admin-admins-controller | delete |
| PATCH | /admin/admins/{id} | admin-admins-controller | update |
| POST | /admin/admins/{id}/mfa/reset | admin-admins-controller | resetMfa |
| POST | /admin/admins/{id}/password | admin-admins-controller | resetPassword |
| GET | /admin/audit | admin-audit-controller | list_5 |
| GET | /admin/audit/{id} | admin-audit-controller | detail_4 |
| GET | /admin/audit/export | admin-audit-controller | export |
| GET | /admin/auth/captcha | admin-auth-controller | captcha |
| POST | /admin/auth/login | admin-auth-controller | login |
| POST | /admin/auth/logout | admin-auth-controller | logout |
| GET | /admin/auth/me | admin-auth-controller | me |
| POST | /admin/auth/mfa/disable | admin-auth-controller | disableMfa |
| POST | /admin/auth/mfa/enable | admin-auth-controller | enableMfa |
| POST | /admin/auth/mfa/setup | admin-auth-controller | setupMfa |
| POST | /admin/auth/mfa/verify | admin-auth-controller | verifyMfa |
| POST | /admin/auth/refresh | admin-auth-controller | refresh |
| GET | /admin/career/capabilities | admin-career-controller | capabilities |
| POST | /admin/career/capability-aliases/merge | admin-career-controller | mergeAlias |
| GET | /admin/career/directions | admin-career-controller | directions |
| POST | /admin/career/extractions/rebuild | admin-career-controller | rebuildExtractions |
| POST | /admin/career/extractions/rebuild-async | admin-career-controller | rebuildExtractionsAsync |
| GET | /admin/career/job-clusters | admin-career-controller | clusters |
| GET | /admin/career/job-clusters/{id} | admin-career-controller | cluster |
| PATCH | /admin/career/job-clusters/{id} | admin-career-controller | updateCluster |
| POST | /admin/career/job-clusters/{id}/split | admin-career-controller | splitCluster |
| POST | /admin/career/job-clusters/{sourceId}/merge-into/{targetId} | admin-career-controller | mergeCluster |
| GET | /admin/career/metrics | admin-career-controller | metrics |
| POST | /admin/career/rebuild | admin-career-controller | rebuild |
| POST | /admin/career/rebuild-async | admin-career-controller | rebuildAsync |
| PATCH | /admin/career/samples/{id} | admin-career-controller | updateSample |
| GET | /admin/career/tasks/{id} | admin-career-controller | task |
| GET | /admin/matches | admin-match-controller | list_4 |
| GET | /admin/matches/{id} | admin-match-controller | detail_3 |
| PATCH | /admin/matches/{id}/review | admin-match-controller | review |
| GET | /admin/overview | admin-overview-controller | overview |
| GET | /admin/parses | admin-parse-controller | list_3 |
| GET | /admin/parses/{id} | admin-parse-controller | detail_2 |
| POST | /admin/parses/{id}/retry | admin-parse-controller | retry |
| POST | /admin/parses/{id}/rule-mode | admin-parse-controller | ruleMode |
| GET | /admin/requests/deletions | admin-requests-controller | listDeletions |
| GET | /admin/requests/deletions/{id} | admin-requests-controller | deletionDetail |
| POST | /admin/requests/deletions/{id}/approve | admin-requests-controller | approveDeletion |
| POST | /admin/requests/deletions/{id}/cancel | admin-requests-controller | cancelDeletion |
| GET | /admin/requests/exports | admin-requests-controller | listExports |
| GET | /admin/requests/exports/{id} | admin-requests-controller | exportDetail |
| POST | /admin/requests/exports/{id}/deliver | admin-requests-controller | deliverExport |
| POST | /admin/requests/exports/{id}/retry | admin-requests-controller | retryExport |
| GET | /admin/roles | admin-roles-controller | list_2 |
| GET | /admin/rules | admin-rule-controller | list_1 |
| POST | /admin/rules/versions | admin-rule-controller | createDraft |
| GET | /admin/rules/versions/{id} | admin-rule-controller | detail_1 |
| PATCH | /admin/rules/versions/{id} | admin-rule-controller | updateDraft |
| GET | /admin/rules/versions/{id}/diff | admin-rule-controller | diff |
| POST | /admin/rules/versions/{id}/publish | admin-rule-controller | publish |
| POST | /admin/rules/versions/{id}/rollback | admin-rule-controller | rollback |
| GET | /admin/settings | admin-settings-controller | read |
| PATCH | /admin/settings | admin-settings-controller | patch |
| POST | /admin/settings/actions | admin-settings-controller | action |
| GET | /admin/settings/backups | admin-settings-controller | backups |
| POST | /admin/settings/backups | admin-settings-controller | backupNow |
| GET | /admin/users | admin-users-controller | list |
| GET | /admin/users/{id} | admin-users-controller | detail |
| POST | /admin/users/{id}/deletions | admin-users-controller | createDeletion |
| POST | /admin/users/{id}/exports | admin-users-controller | createExport |
| PATCH | /admin/users/{id}/status | admin-users-controller | updateStatus |

## 数据结构（120 个）

AdminBackupVO、AdminCaptchaVO、AdminCreateRequest、AdminLoginRequest、AdminLoginVO、AdminMfaCodeRequest、AdminMfaDisableRequest、AdminMfaSetupVO、AdminMfaVerifyRequest、AdminPasswordResetRequest、AdminProfileVO、AdminRefreshRequest、AdminSettingsPatch、AdminSettingsVO、AdminUpdateRequest、AdminUserListVO、AdminUserVO、Alert、ApiResponseAdminBackupVO、ApiResponseAdminCaptchaVO、ApiResponseAdminLoginVO、ApiResponseAdminMfaSetupVO、ApiResponseAdminProfileVO、ApiResponseAdminSettingsVO、ApiResponseAdminUserListVO、ApiResponseAdminUserVO、ApiResponseAuditLogPageVO、ApiResponseAuditLogVO、ApiResponseCareerAliasVO、ApiResponseCareerClusterDetailVO、ApiResponseCareerClusterPageVO、ApiResponseCareerDirectionTreeVO、ApiResponseCareerExtractionRebuildVO、ApiResponseCareerMetricsVO、ApiResponseCareerRebuildVO、ApiResponseCareerTaskVO、ApiResponseDeletionPageVO、ApiResponseDeletionRequestVO、ApiResponseExportPageVO、ApiResponseExportRequestVO、ApiResponseListCareerCapabilityOptionVO、ApiResponseMatchReportDetailVO、ApiResponseMatchReportPageVO、ApiResponseMatchReportVO、ApiResponseOkVO、ApiResponseOverviewVO、ApiResponseParseTaskDetailVO、ApiResponseParseTaskPageVO、ApiResponseRoleListVO、ApiResponseRuleDiffVO、ApiResponseRuleVersionDetailVO、ApiResponseRuleVersionPageVO、ApiResponseRuleVersionVO、ApiResponseUserDetailVO、ApiResponseUserPageVO、ApiResponseUserSummaryVO、AuditLogPageVO、AuditLogVO、BackupFile、CareerAliasMergeRequest、CareerAliasVO、CareerCapabilityOptionVO、CareerCapabilitySet、CareerCapabilityStat、CareerClusterDetailVO、CareerClusterPageVO、CareerClusterSplitRequest、CareerClusterUpdateRequest、CareerClusterVO、CareerDirectionTreeVO、CareerDirectionVO、CareerExtractionRebuildVO、CareerFamilyVO、CareerMetricDailyVO、CareerMetricDirectionVO、CareerMetricsVO、CareerRebuildVO、CareerSampleUpdateRequest、CareerSampleVO、CareerTaskVO、DeletionCreateRequest、DeletionPageVO、DeletionRequestVO、ErrorBucket、ExportCreateRequest、ExportPageVO、ExportRequestVO、FeatureFlags、Flags、Kpis、MatchReportDetailVO、MatchReportPageVO、MatchReportVO、MatchReviewEventVO、MatchReviewRequest、Model、ModelConfig、OkVO、OverviewVO、ParseTaskDetailVO、ParseTaskPageVO、ParseTaskVO、Retention、RetentionPolicy、RoleListVO、RoleVO、RuleDiffVO、RuleDraftCreateRequest、RuleDraftUpdateRequest、RuleVersionDetailVO、RuleVersionPageVO、RuleVersionVO、RuntimeInfo、SettingsActionRequest、TrendPoint、UserDataRequestVO、UserDetailVO、UserPageVO、UserStatusUpdateRequest、UserSummaryVO

