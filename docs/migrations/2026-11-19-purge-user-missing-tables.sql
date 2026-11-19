-- 迁移时间：2026-11-19
-- 背景：2026-11-10 删除全部物理外键后，原先依赖 ON DELETE CASCADE 的表不会再自动清理。
-- 本迁移只重建 purge_user，补齐 2026-10-25 之后新增的个人数据表；不改表结构。
-- 影响：用户注销/管理员删除工单执行 purge_user 后，下列表不再留下孤儿数据。

SET NAMES utf8mb4;
USE offerdesk;

DROP PROCEDURE IF EXISTS purge_user;

DELIMITER $$

CREATE PROCEDURE purge_user(IN p_user_id BIGINT UNSIGNED)
BEGIN
  DECLARE v_user_purge_at DATETIME(3) DEFAULT NULL;
  DECLARE v_ticket_purge_at DATETIME(3) DEFAULT NULL;
  DECLARE v_ticket_count INT DEFAULT 0;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;
  SELECT purge_at INTO v_user_purge_at FROM users WHERE id = p_user_id;
  SELECT COUNT(*), MIN(purge_at) INTO v_ticket_count, v_ticket_purge_at
  FROM deletion_requests
  WHERE user_id = p_user_id
    AND status IN ('COOLING', 'PURGE_QUEUED');

  IF v_user_purge_at IS NULL OR v_user_purge_at > CURRENT_TIMESTAMP(3)
      OR v_ticket_count = 0 OR v_ticket_purge_at > CURRENT_TIMESTAMP(3) THEN
    SIGNAL SQLSTATE '40905' SET MESSAGE_TEXT = '冷静期未结束，禁止删除用户数据';
  END IF;

  -- 2026-10-25 之后新增、原先依赖外键级联删除的个人数据。
  DELETE FROM user_profiles WHERE user_id = p_user_id;
  DELETE FROM ai_analyses WHERE user_id = p_user_id;
  DELETE FROM career_events WHERE user_id = p_user_id;
  DELETE FROM career_direction_feedback WHERE user_id = p_user_id;
  DELETE FROM user_capability_snapshots WHERE user_id = p_user_id;
  DELETE FROM user_capability_evidence WHERE user_id = p_user_id;
  DELETE FROM user_capability_overrides WHERE user_id = p_user_id;
  DELETE FROM job_capability_extractions WHERE user_id = p_user_id;

  -- 原有业务数据。
  DELETE FROM follow_up_tasks WHERE user_id = p_user_id;
  DELETE FROM application_events WHERE user_id = p_user_id;
  DELETE FROM interviews WHERE user_id = p_user_id;
  DELETE FROM reviews WHERE user_id = p_user_id;
  DELETE FROM applications WHERE user_id = p_user_id;
  DELETE FROM job_requirements WHERE user_id = p_user_id;
  DELETE FROM job_sources WHERE user_id = p_user_id;
  DELETE FROM resume_optimizations WHERE user_id = p_user_id;
  DELETE FROM resume_imports WHERE user_id = p_user_id;
  DELETE FROM match_reports WHERE user_id = p_user_id;
  DELETE FROM jobs WHERE user_id = p_user_id;
  DELETE FROM resume_versions WHERE user_id = p_user_id;
  DELETE FROM resume_items WHERE user_id = p_user_id;
  DELETE FROM resumes WHERE user_id = p_user_id;
  DELETE FROM notification_consents WHERE user_id = p_user_id;
  DELETE FROM reminder_settings WHERE user_id = p_user_id;

  -- 导出/注销工单保留脱敏记录，供审计和交付追踪。
  UPDATE exports SET user_id = NULL, file_key = NULL WHERE user_id = p_user_id;

  UPDATE deletion_requests
  SET user_id = NULL,
      status = 'PURGED',
      processed_at = COALESCE(processed_at, CURRENT_TIMESTAMP(3))
  WHERE user_id = p_user_id;

  UPDATE audit_logs SET user_id = 0 WHERE user_id = p_user_id;
  DELETE FROM analyzer_logs WHERE user_id = p_user_id;
  DELETE FROM users WHERE id = p_user_id;
  COMMIT;
END$$

DELIMITER ;
