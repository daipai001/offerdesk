# 规划中：管理端

`openapi-admin-v1.9.yaml`（1.9.5）是运营管理端的契约，**当前已实现**：
管理端控制器在 `backend/src/main/java/com/offerdesk/module/admin`，页面在 `frontend/admin-web`，
数据库表见 `docs/schema-v1.9-admin.sql`。

已实现范围：认证（图形验证码、refresh / 退出 / 会话即时吊销、MFA 两步验证接口）、总览、用户与账号状态、解析、匹配、规则版本与发布（行级编辑 + CSV 导入导出）、审计、数据工单、系统设置、管理员账号写接口与角色选项。
MFA 前后端均已开放，入口在「系统设置 → 我的账号安全」；管理员重置他人 MFA 仍只有 API，没有界面按钮。

计划内的管理端功能已全部实现。

## 规划中：职业方向模块

- 规格：[spec/career-direction/spec.md](spec/career-direction/spec.md)
- 任务：[spec/career-direction/tasks.md](spec/career-direction/tasks.md)
- 定位：从简历、所有用户共同贡献的去重岗位语料和投递结果中提取用户能力，给出主线方向、探索方向、能力缺口和下一步投递建议；管理端提供「岗位能力库」查看岗位标题簇和大众能力；与单岗位定制优化分离。
