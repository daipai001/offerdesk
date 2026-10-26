-- OfferDesk 解析脱敏设置迁移
-- 目标：MySQL 8.0.16+
-- users.desensitize_before_parse：解析 JD / 简历前是否对手机号、邮箱、身份证、姓名做脱敏。
-- 默认开启；用户可在「我的 → 外部解析前脱敏」关闭。

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN desensitize_before_parse TINYINT(1) NOT NULL DEFAULT 1
    COMMENT '解析前是否脱敏：1 开启，0 关闭' AFTER city;
