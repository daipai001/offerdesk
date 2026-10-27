-- OfferDesk v1.13 数据库增量（在 schema-v1.12-resume-optimization.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 注销语义改为立即物理删除，不再保留 7 天冷却窗口。
-- 如果已经执行过 docs/migrations/2026-10-25-immediate-account-deletion.sql，请不要重复执行本文件。

SET NAMES utf8mb4;

ALTER TABLE deletion_requests
  DROP CHECK ck_del_purge_window;
