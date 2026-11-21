# OfferDesk 用户端接口契约快照

本文件由 `docs/tools/export-api-contract.ps1` 从运行中的 SpringDoc 导出，是当前实现的机器可校验视图。
接口或字段变更后重新运行脚本即可刷新；面向人的逐接口说明见 `docs/OfferDesk-接口文档-*.docx`。

## 接口清单（76 个路径）

| 方法 | 路径 | 模块 | operationId |
| --- | --- | --- | --- |
| GET | /api/v1/applications | application-controller | list_2 |
| POST | /api/v1/applications | application-controller | create_3 |
| GET | /api/v1/applications/{id} | application-controller | detail_3 |
| GET | /api/v1/applications/{id}/events | application-controller | events |
| GET | /api/v1/applications/{id}/interviews | interview-controller | list_4 |
| POST | /api/v1/applications/{id}/interviews | interview-controller | create_5 |
| POST | /api/v1/applications/{id}/revert | application-controller | revert |
| GET | /api/v1/applications/{id}/reviews | review-controller | list_3 |
| POST | /api/v1/applications/{id}/reviews | review-controller | create_4 |
| PATCH | /api/v1/applications/{id}/status | application-controller | updateStatus |
| POST | /api/v1/applications/{id}/withdraw | application-controller | withdraw |
| POST | /api/v1/auth/logout | auth-controller | logout |
| POST | /api/v1/auth/refresh | auth-controller | refresh |
| POST | /api/v1/auth/wechat/login | auth-controller | login |
| POST | /api/v1/auth/wechat/profile-preview | auth-controller | preview |
| GET | /api/v1/career/directions | career-controller | directions |
| GET | /api/v1/career/directions/{code}/capabilities | career-controller | capabilities |
| POST | /api/v1/career/events | career-controller | event |
| POST | /api/v1/career/feedback | career-controller | feedback |
| GET | /api/v1/career/job-options | career-controller | jobOptions |
| GET | /api/v1/career/jobs | career-controller | recommendedJobs |
| GET | /api/v1/career/profile | career-controller | profile |
| PATCH | /api/v1/career/profile/capabilities/{code} | career-controller | overrideCapability |
| GET | /api/v1/career/recommendations | career-controller | recommendations |
| GET | /api/v1/exports | export-controller | list_1 |
| POST | /api/v1/exports | export-controller | create_2 |
| GET | /api/v1/exports/{id} | export-controller | detail_2 |
| GET | /api/v1/exports/{id}/download | export-controller | download |
| GET | /api/v1/health | health-controller | health |
| GET | /api/v1/health/ready | health-controller | ready |
| PATCH | /api/v1/interviews/{id} | interview-controller | update_4 |
| GET | /api/v1/jobs | job-controller | list |
| POST | /api/v1/jobs | job-controller | create_1 |
| DELETE | /api/v1/jobs/{id} | job-controller | delete_1 |
| GET | /api/v1/jobs/{id} | job-controller | detail_1 |
| PATCH | /api/v1/jobs/{id} | job-controller | update_3 |
| POST | /api/v1/jobs/{id} | job-controller | updateViaPost |
| POST | /api/v1/jobs/{id}/abandon | job-controller | abandon |
| PATCH | /api/v1/jobs/{id}/decision | job-controller | changeDecision |
| POST | /api/v1/jobs/{id}/decision | job-controller | changeDecisionViaPost |
| POST | /api/v1/jobs/{id}/match | match-controller | generate |
| POST | /api/v1/jobs/{id}/merge | job-controller | merge |
| GET | /api/v1/jobs/{id}/parse | job-controller | parseStatus |
| POST | /api/v1/jobs/{id}/parse | job-controller | parse |
| GET | /api/v1/jobs/{id}/reports | match-controller | history |
| PATCH | /api/v1/jobs/{id}/requirements | job-controller | updateRequirements |
| POST | /api/v1/jobs/{id}/requirements | job-controller | updateRequirementsViaPost |
| POST | /api/v1/jobs/{id}/stash | job-controller | stash |
| POST | /api/v1/jobs/imports/image | job-controller | importImage |
| POST | /api/v1/jobs/imports/link | job-controller | importLink |
| DELETE | /api/v1/me | me-controller | deleteAccount |
| GET | /api/v1/me | me-controller | me |
| POST | /api/v1/me/avatar | me-controller | updateAvatar |
| GET | /api/v1/me/deletion | me-controller | deletionStatus |
| POST | /api/v1/me/deletion/cancel | me-controller | cancelDeletion |
| POST | /api/v1/me/deletion/step-up | me-controller | deletionStepUp |
| PATCH | /api/v1/me/privacy | me-controller | updatePrivacy |
| PATCH | /api/v1/me/profile | me-controller | updateProfile |
| GET | /api/v1/me/reminder-settings | me-controller | reminderSettings |
| PATCH | /api/v1/me/reminder-settings | me-controller | updateReminderSettings |
| GET | /api/v1/me/user-profile | user-profile-controller | get |
| PATCH | /api/v1/me/user-profile | user-profile-controller | update_2 |
| GET | /api/v1/notifications/config | notification-controller | config |
| POST | /api/v1/notifications/consent | notification-controller | consent |
| GET | /api/v1/reports/{id} | match-controller | report |
| GET | /api/v1/reports/{id}/ai-analysis | match-controller | aiAnalysis |
| POST | /api/v1/reports/{id}/ai-analysis | match-controller | generateAiAnalysis |
| PATCH | /api/v1/reports/{id}/items/{requirementId} | match-controller | updateJudgement |
| GET | /api/v1/resume | resume-controller | overview_1 |
| POST | /api/v1/resume/imports | resume-controller | upload |
| GET | /api/v1/resume/imports/{id} | resume-controller | importDetail |
| POST | /api/v1/resume/imports/{id}/confirm | resume-controller | confirmImport |
| POST | /api/v1/resume/items | resume-controller | create |
| DELETE | /api/v1/resume/items/{id} | resume-controller | delete |
| PATCH | /api/v1/resume/items/{id} | resume-controller | update_1 |
| POST | /api/v1/resume/items/batch-delete | resume-controller | deleteBatch |
| POST | /api/v1/resume/optimizations | resume-controller | createOptimization |
| GET | /api/v1/resume/optimizations/{id} | resume-controller | optimization |
| POST | /api/v1/resume/optimizations/{id}/accept | resume-controller | acceptOptimization |
| POST | /api/v1/resume/resumes | resume-controller | createResume |
| DELETE | /api/v1/resume/resumes/{id} | resume-controller | deleteResume |
| PATCH | /api/v1/resume/resumes/{id} | resume-controller | renameResume |
| POST | /api/v1/resume/resumes/{id}/switch | resume-controller | switchResume |
| POST | /api/v1/resume/versions | resume-controller | createVersion |
| DELETE | /api/v1/resume/versions/{id} | resume-controller | deleteVersion |
| GET | /api/v1/resume/versions/{id} | resume-controller | versionDetail |
| PATCH | /api/v1/resume/versions/{id}/default | resume-controller | legacySwitchVersion |
| POST | /api/v1/resume/versions/{id}/switch | resume-controller | switchVersion |
| GET | /api/v1/stats/overview | stats-controller | overview |
| GET | /api/v1/tasks/{id} | task-controller | detail |
| PATCH | /api/v1/tasks/{id} | task-controller | update |
| POST | /api/v1/tasks/{id}/snooze | task-controller | snooze |
| GET | /api/v1/tasks/done | task-controller | done |
| GET | /api/v1/tasks/pending | task-controller | pending |
| GET | /api/v1/tasks/today | task-controller | today |

## 数据结构（194 个）

AiAnalysisVO、ApiResponseAiAnalysisVO、ApiResponseApplicationDetailResponse、ApiResponseApplicationEventListResponse、ApiResponseApplicationListResponse、ApiResponseApplicationStatusUpdateResponse、ApiResponseApplicationSummary、ApiResponseAuthResponse、ApiResponseCareerDirectionCapabilitiesVO、ApiResponseCareerDirectionTreeVO、ApiResponseCareerFeedbackVO、ApiResponseCareerJobOptionsVO、ApiResponseCareerRecommendationVO、ApiResponseCareerRecommendedJobsVO、ApiResponseCursorPageJobSummary、ApiResponseDeletionStatusVO、ApiResponseDeletionStepUpVO、ApiResponseDoneTasksResponse、ApiResponseExportListResponse、ApiResponseExportTaskVO、ApiResponseInterviewListResponse、ApiResponseInterviewVO、ApiResponseJobCreatedResponse、ApiResponseJobDecisionResponse、ApiResponseJobDetailVO、ApiResponseJobTextImportResponse、ApiResponseJobUpdateResponse、ApiResponseMapStringObject、ApiResponseMatchReportListResponse、ApiResponseMatchReportVO、ApiResponseMeResponse、ApiResponseNotificationConfigVO、ApiResponseNotificationConsentVO、ApiResponseParseStatusVO、ApiResponsePendingTasksResponse、ApiResponseRefreshResponse、ApiResponseReminderSettingsVO、ApiResponseRequirementOpsResponse、ApiResponseResumeBatchDeleteResponse、ApiResponseResumeDeleteResponse、ApiResponseResumeImportConfirmResponse、ApiResponseResumeImportVO、ApiResponseResumeItemMutationResponse、ApiResponseResumeOptimizationVO、ApiResponseResumeResponse、ApiResponseResumeSummaryVO、ApiResponseResumeVersionDetailVO、ApiResponseResumeVersionVO、ApiResponseReviewListResponse、ApiResponseReviewVO、ApiResponseStatsOverviewResponse、ApiResponseTaskDetailVO、ApiResponseTaskSnoozeResponse、ApiResponseTaskUpdateResponse、ApiResponseTodayTasksResponse、ApiResponseUserCapabilityProfileVO、ApiResponseUserProfileVO、ApiResponseVoid、ApiResponseWechatProfilePreviewVO、ApplicationDetailResponse、ApplicationEventListResponse、ApplicationEventVO、ApplicationListResponse、ApplicationRevertRequest、ApplicationStatusUpdateRequest、ApplicationStatusUpdateResponse、ApplicationSummary、ApplicationWithdrawRequest、AuthResponse、Behavior、CareerCapabilityLabelVO、CareerCapabilityOverrideRequest、CareerDirectionCapabilitiesVO、CareerDirectionMatchVO、CareerDirectionOptionVO、CareerDirectionTreeVO、CareerDirectionVO、CareerEventRequest、CareerFamilyOptionVO、CareerFamilyVO、CareerFeedbackRequest、CareerFeedbackVO、CareerGapVO、CareerJobOptionsVO、CareerJobOptionVO、CareerNeighborVO、CareerRecommendationVO、CareerRecommendedJobsVO、CareerWeeklyActionVO、ChannelStat、Counts、Coverage、CreateApplicationRequest、CreateJobRequest、CursorPageJobSummary、DeleteAccountRequest、DeletionStatusVO、DeletionStepUpRequest、DeletionStepUpVO、DoneTasksResponse、ExportListResponse、ExportRequest、ExportTaskVO、FamilyCount、FunnelStage、GapItem、Gate、GateItem、InputSnapshot、InterviewCreateRequest、InterviewListResponse、InterviewUpdateRequest、InterviewVO、JobAbandonRequest、JobCapabilityVO、JobCreatedResponse、JobDecisionRequest、JobDecisionResponse、JobDetailVO、JobLinkImportRequest、JobMergeRequest、JobStashRequest、JobSummary、JobTextImportResponse、JobUpdateRequest、JobUpdateResponse、MatchItem、MatchItemJudgementRequest、MatchReportListResponse、MatchReportSummaryVO、MatchReportVO、MatchRequest、MeResponse、Notice、NotificationConfigVO、NotificationConsentRequest、NotificationConsentVO、ParseJobRequest、ParseStatusVO、PendingTasksResponse、PrivacyUpdateRequest、ProfileUpdateRequest、Quiet、RefreshRequest、RefreshResponse、ReminderSettingsUpdateRequest、ReminderSettingsVO、RequirementOp、RequirementOpsRequest、RequirementOpsResponse、RequirementVO、ResumeBatchDeleteResponse、ResumeCreateRequest、ResumeDeleteResponse、ResumeImportConfirmRequest、ResumeImportConfirmResponse、ResumeImportItem、ResumeImportVO、ResumeItemBatchDeleteRequest、ResumeItemCreateRequest、ResumeItemMutationResponse、ResumeItemUpdateRequest、ResumeItemVO、ResumeOptimizationAcceptRequest、ResumeOptimizationRequest、ResumeOptimizationVO、ResumeRenameRequest、ResumeResponse、ResumeSummaryVO、ResumeVersionDetailVO、ResumeVersionVO、ReviewCreateRequest、ReviewListResponse、ReviewVO、SkillItem、Stats、StatsOverviewResponse、Suggestion、Summary、TaskDetailVO、TaskSnoozeRequest、TaskSnoozeResponse、TaskSummary、TaskUpdateRequest、TaskUpdateResponse、TodayTasksResponse、UserCapabilityProfileVO、UserCapabilityVO、UserProfileUpdateRequest、UserProfileVO、UserSummary、WechatLoginRequest、WechatPreviewRequest、WechatProfilePreviewVO

