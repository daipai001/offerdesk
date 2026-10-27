# 数据库迁移

## 规则

- 迁移文件按文件名排序执行，只能追加，不要修改已经执行过的文件。
- 新环境先执行基础 schema，再执行本目录的增量迁移：
  1. `docs/schema-v1.8(1).sql`
  2. `docs/schema-v1.9-admin.sql`
  3. `backend/scripts/migrate.ps1`
- 已有数据库第一次接入迁移脚本时，先备份，再执行：
  `backend/scripts/migrate.ps1 -Baseline`
  该命令只登记现有迁移，不重复执行 SQL。
- 备份文件已移到 `docs/backups/`，不会被迁移脚本执行。
- 历史增量 `schema-v1.10` ~ `schema-v1.14` 已归档到 `docs/archive/schema/`，仅用于对照，不要重复执行。
- 不要把包含 `DROP TABLE` 的 mysqldump 文件放进本目录。

## 示例

```powershell
# 查看将执行哪些迁移
backend/scripts/migrate.ps1 -DryRun

# 已有数据库登记基线
backend/scripts/migrate.ps1 -Baseline

# 执行未应用的迁移
backend/scripts/migrate.ps1
```

如果 `mysql` 不在 PATH，用 `-Mysql` 指定完整路径：

```powershell
backend/scripts/migrate.ps1 -Mysql 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -Baseline
```

脚本使用 `schema_migrations` 表记录执行历史。生产环境建议由 CI/CD 在发布前执行，并保留数据库备份。
