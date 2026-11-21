# OfferDesk 后端结构说明

## 1. 目录原则

后端按“端 → 业务模块 → 三层 + domain”组织，避免把几十个 Service、DTO、VO 平铺在同一层目录。

```text
com.offerdesk
├─ common/                       公共基础设施，两端共用
│  ├─ api/                       统一响应、错误码、全局异常
│  ├─ ai/                        AiClient / AiVisionClient / AI 配置
│  ├─ csv/                       CSV 转义
│  ├─ integration/wechat/        微信接口客户端
│  ├─ observability/             analyzer_logs 等跨模块观测数据
│  ├─ paging/                    游标分页与 PageSupport（limit/cursor/hasMore）
│  ├─ ratelimit/                 限流（Lua 原子 INCR+TTL）
│  ├─ security/                  AES-GCM 加解密、备份流式加密、启动期密钥占位值校验
│  ├─ settings/                  system_settings 读取（service/mapper/domain）
│  ├─ storage/                   本地 / OSS 文件存储
│  ├─ util/                      UserTime / AdminTime / Strings / AfterCommit
│  └─ web/                       请求上下文、健康检查（liveness/readiness）、安全响应头
├─ config/                       应用级配置（OpenAPI、CORS）
└─ module/
   ├─ user/                      小程序用户端
   │  ├─ auth/                   登录、JWT、协议版本
   │  ├─ ai/                     AI 统一准入、用量预算、用户授权
   │  ├─ account/                账号、资料、隐私、注销（微信 step-up 二次认证）
   │  ├─ job/                    岗位、JD 解析、导入、要求项、能力抽取
   │  ├─ resume/                 简历、版本、导入、优化
   │  ├─ application/            投递、面试、复盘
   │  ├─ match/                  匹配评分、报告、AI 解读
   │  ├─ career/                 职业方向、公共岗位市场、推荐
   │  ├─ capability/             用户能力画像
   │  ├─ task/                   跟办任务、提醒
   │  ├─ export/                 数据导出
   │  ├─ notification/           订阅消息
   │  ├─ stats/                  统计
   │  └─ storage/                文件生命周期清理与注销清理 outbox
   └─ admin/                     运营管理后台
      ├─ auth/                   管理端登录、MFA、会话、权限
      ├─ admins/                 管理员与角色
      ├─ users/                  用户目录
      ├─ settings/               系统设置、数据库备份、保留策略
      ├─ rules/                  规则版本与发布
      ├─ matches/                匹配质量复核
      ├─ parses/                 解析任务
      ├─ career/                 岗位能力库
      ├─ overview/               运营总览
      ├─ audit/                  审计日志
      └─ requests/               导出 / 删除工单
```

每个业务模块内部固定分层：

```text
controller/          只处理 HTTP 参数、权限和响应
service/             业务接口
service/impl/        业务实现，@Service / @Transactional 放在实现类
mapper/              MyBatis Mapper
domain/entity/       数据库行映射
domain/dto/          接收前端参数
domain/vo/           返回前端视图
config/              仅该模块使用的配置
support/             仅该模块使用的无状态规则/工具
scheduler/           仅该模块使用的定时任务
event/               仅该模块使用的事件
```

## 2. 依赖规则

1. Controller 只依赖 `service` 接口，不直接依赖实现类。
2. 跨模块调用优先依赖对方的 `service` 接口；确需读取只读数据时才允许跨模块 Mapper。
3. `common` 不反向依赖业务模块；业务模块可以依赖 `common`。
4. Mapper 只做数据访问，不写业务判断。
5. DTO / VO 不承载业务逻辑；实体不直接作为接口出参。
6. 定时任务放在所属业务模块的 `scheduler`，避免 `user.support.scheduler` 继续膨胀。
7. 时间转换统一走 `UserTime`（用户端）或 `AdminTime`（管理端），不要在 Service 里重复写 `atOffset(UTC).atZoneSameInstant(...)`。
8. 字符串清洗统一走 `Strings.blankToNull`；分页参数统一走 `PageSupport`，不要在列表服务里复制 cursor 解析和 limit 校验。
9. 管理端权限码统一使用 `AdminPermissions`，注解和 Service 二次校验共用同一常量。

## 3. 数据库约束

- 不使用物理外键，避免分库、批量写入、逻辑删除和归档流程被数据库约束绑死。
- 归属关系由应用层校验：所有业务查询都带 `user_id`，写入前校验资源存在且属于当前用户。
- 撤销/归档使用软删除字段；注销清理由 `purge_user` 存储过程处理。
- `2026-11-19-purge-user-missing-tables.sql` 补齐了画像、AI 分析、职业事件、能力证据、岗位能力抽取等表的清理；后续新增带 `user_id` 的表必须同步更新 `purge_user` 和巡检 SQL。
- `file_cleanup_tasks` 是注销文件清理 outbox：先登记 WAITING，数据库删除成功后置 READY，失败按 `next_retry_at` 重试。
- 发布后执行 `docs/sql/check-orphans.sql`，所有检查应返回 0 行。
- 新库初始化脚本 `deploy/init-db.sh` / `deploy/init-db.ps1` 会在迁移后强制校验物理外键数量为 0。

## 4. 新增模块检查清单

- [ ] 目录为 `module/{user|admin}/{module}/controller|service|service/impl|mapper|domain/...`
- [ ] Controller 依赖 Service 接口
- [ ] Service 实现类使用 `@Service`，事务写在实现类
- [ ] 查询带 `user_id` 或管理端权限校验
- [ ] 新增表不创建物理外键
- [ ] 新增带 `user_id` 的表同步更新 `purge_user` 与 `docs/sql/check-orphans.sql`
- [ ] 新增用户文件存储时同步登记 `file_cleanup_tasks` 清理目标
- [ ] 时间、字符串、分页优先复用 `common/util` 与 `common/paging`
- [ ] 补单测 / 集成测试
- [ ] 更新本文件和 README
