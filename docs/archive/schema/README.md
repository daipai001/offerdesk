# 历史增量 schema

这里保留 `schema-v1.10` 到 `schema-v1.14` 的历史增量 SQL，仅用于对照。

当前数据库变更以 `docs/migrations/` 为准；新环境请执行基础 schema（`docs/schema-v1.8(1).sql`、`docs/schema-v1.9-admin.sql`）后运行 `backend/scripts/migrate.ps1`，不要再执行本目录文件，避免重复变更。
