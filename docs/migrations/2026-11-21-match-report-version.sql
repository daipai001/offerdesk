-- 迁移时间：2026-11-21
-- 目的：match_reports.items/gaps 是整份 JSON，人工改判需要乐观锁，避免并发覆盖。
-- 只新增列，不改历史数据；已有报告 version 从 0 开始。

SET NAMES utf8mb4;
USE offerdesk;

ALTER TABLE match_reports
    ADD COLUMN version INT NOT NULL DEFAULT 0 AFTER review_status;
