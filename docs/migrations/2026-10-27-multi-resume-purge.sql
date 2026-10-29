-- 迁移时间：2026-10-27
-- 关联增量：docs/migrations/2026-10-27-multi-resume.sql
-- 内容：purge_user 存储过程补上 resumes 的物理删除。
-- resume_items / resume_versions 通过 (id, user_id)、(resume_id, user_id) 外键指向 resumes，
-- 因此必须在删除条目与版本之后、删除 users 之前删除 resumes，否则注销会因外键约束失败。

SET NAMES utf8mb4;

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
    SIGNAL SQLSTATE '40905' SET MESSAGE_TEXT = '冷静期未结束，禁止清理用户数据';
  END IF;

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
