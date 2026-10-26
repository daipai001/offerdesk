-- OfferDesk 能力/决策闭环补充迁移
-- 目标：MySQL 8.0.16+
-- 1. users.city：用于匹配报告的城市硬门槛，用户资料原先缺少常驻城市字段。
-- 2. jobs.decision_note：暂存 / 放弃时记录原因备注，原表只有 archive_reason 枚举。

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN city VARCHAR(64) NULL COMMENT '常驻城市，用于城市硬门槛' AFTER avatar_url;

ALTER TABLE jobs
  ADD COLUMN decision_note VARCHAR(255) NULL COMMENT '暂存 / 放弃原因备注' AFTER decision;
