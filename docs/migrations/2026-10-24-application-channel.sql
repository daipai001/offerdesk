-- 2026-10-24 投递渠道归属
-- 背景：jobs.channel 记录岗位来源，但用户可能从内推看到岗位、实际通过官网投递。
-- 本次在 applications 记录实际投递渠道，避免来源丢失。
-- 执行前备份；本文件为开发库增量迁移，上线前需纳入 Flyway / Liquibase。

USE offerdesk;

ALTER TABLE applications
  ADD COLUMN application_channel VARCHAR(16) NOT NULL DEFAULT 'OTHER'
    COMMENT '本次投递实际使用的渠道：BOSS/OFFICIAL/REFERRAL/GROUP/OTHER'
    AFTER job_id;

-- 历史数据没有单独记录投递渠道，只能按岗位来源回填；无法识别的保持 OTHER
UPDATE applications a
JOIN jobs j ON j.id = a.job_id
SET a.application_channel = j.channel
WHERE a.application_channel = 'OTHER'
  AND j.channel IN ('BOSS', 'OFFICIAL', 'REFERRAL', 'GROUP', 'OTHER');
