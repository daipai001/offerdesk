-- OfferDesk 微信订阅消息迁移
-- 目标：MySQL 8.0.16+
-- follow_up_tasks.notified_at：记录任务是否已通过微信订阅消息推送。
-- 未推送（NULL）的到期任务会被通知调度器拾取；推送成功后写入时间，避免重复发送。

SET NAMES utf8mb4;

ALTER TABLE follow_up_tasks
  ADD COLUMN notified_at DATETIME(3) NULL COMMENT '微信订阅消息发送时间；NULL 表示未推送' AFTER snooze_count;

CREATE INDEX idx_task_notify ON follow_up_tasks (status, plan_at, notified_at);
