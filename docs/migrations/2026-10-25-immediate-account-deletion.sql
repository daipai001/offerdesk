-- OfferDesk v1.13 增量：注销改为立即删除
-- 目标：MySQL 8.0.16+
-- 取消删除工单的 7 天窗口约束，允许立即写入 PURGE_QUEUED 工单并调用 purge_user。

SET NAMES utf8mb4;

ALTER TABLE deletion_requests
  DROP CHECK ck_del_purge_window;
