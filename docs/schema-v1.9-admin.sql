-- OfferDesk admin schema v1.9（运营管理端迁移）
-- 基线：schema-v1.8.sql（用户端契约），本文件只做管理端增量，不修改 v1.8 的语义。
-- 目标：MySQL 8.0.16+；执行顺序必须与本文件一致。
-- 一次性迁移：不要重复执行；ADD COLUMN 重复执行会报错。
-- 迁移管理：当前仅用于开发库手工执行；上线前必须引入 Flyway / Liquibase，记录迁移历史与失败恢复。
-- 对齐：admin.html 运营管理后台 / openapi-admin-v1.9.yaml（管理端 OpenAPI 1.9.1）
--
-- 设计边界：
--   1) 管理端不展示简历、JD 全文或模型请求原文；admin 只能读任务元数据、统计和审计记录。
--   2) 管理员与用户是两套账号体系；admin_users 不复用 users。
--   3) 删除必须进入 7 天冷静期；deletion_requests 只允许到期后清理。
--   4) 规则发布/回滚以 rule_versions 为版本头，规则行通过 rule_version_id 归属版本。
--   5) 导出复用 v1.8 的 exports 表，补交付状态和管理员操作字段；删除使用新表。

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ============================================================
-- 1. 管理员账号与 RBAC
-- ============================================================

-- 1.1 admin_users
CREATE TABLE IF NOT EXISTS admin_users (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  email VARCHAR(255) NOT NULL,
  password_hash VARCHAR(255) NOT NULL COMMENT 'Argon2id/bcrypt 哈希；禁止存明文',
  display_name VARCHAR(64) NOT NULL,
  status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DISABLED',
  mfa_enabled TINYINT(1) NOT NULL DEFAULT 0,
  mfa_secret_ref VARCHAR(128) NULL COMMENT '密钥管理服务引用，不存明文密钥',
  failed_login_count SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  locked_until DATETIME(3) NULL,
  last_login_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_email (email),
  KEY idx_admin_status (status, created_at),
  CONSTRAINT ck_admin_status CHECK (status IN ('ACTIVE', 'DISABLED')),
  CONSTRAINT ck_admin_mfa CHECK (mfa_enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1.2 admin_roles
CREATE TABLE IF NOT EXISTS admin_roles (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  code VARCHAR(32) NOT NULL COMMENT 'OPS_ADMIN / OPS_VIEWER / SECURITY_AUDITOR',
  name VARCHAR(64) NOT NULL,
  description VARCHAR(255) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1.3 admin_permissions
CREATE TABLE IF NOT EXISTS admin_permissions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  code VARCHAR(64) NOT NULL COMMENT 'user.read / user.status / parse.retry / rule.publish ...',
  description VARCHAR(255) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_permission_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1.4 admin_role_permissions
CREATE TABLE IF NOT EXISTS admin_role_permissions (
  role_id BIGINT UNSIGNED NOT NULL,
  permission_id BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (role_id, permission_id),
  CONSTRAINT fk_arp_role FOREIGN KEY (role_id) REFERENCES admin_roles(id) ON DELETE CASCADE,
  CONSTRAINT fk_arp_permission FOREIGN KEY (permission_id) REFERENCES admin_permissions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1.5 admin_user_roles
CREATE TABLE IF NOT EXISTS admin_user_roles (
  admin_id BIGINT UNSIGNED NOT NULL,
  role_id BIGINT UNSIGNED NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (admin_id, role_id),
  CONSTRAINT fk_aur_admin FOREIGN KEY (admin_id) REFERENCES admin_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_aur_role FOREIGN KEY (role_id) REFERENCES admin_roles(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 1.6 admin_sessions（刷新令牌轮换与吊销）
CREATE TABLE IF NOT EXISTS admin_sessions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  admin_id BIGINT UNSIGNED NOT NULL,
  refresh_token_hash CHAR(64) NOT NULL COMMENT 'SHA-256(refresh_token)',
  ip VARCHAR(45) NULL,
  user_agent VARCHAR(255) NULL,
  expires_at DATETIME(3) NOT NULL,
  revoked_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_admin_refresh (refresh_token_hash),
  KEY idx_admin_session_expiry (admin_id, expires_at),
  CONSTRAINT fk_as_admin FOREIGN KEY (admin_id) REFERENCES admin_users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- 2. 规则版本头（发布/回滚/diff）
-- ============================================================

CREATE TABLE IF NOT EXISTS rule_versions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  rule_type VARCHAR(16) NOT NULL COMMENT 'JOB_FAMILY / SKILL_ALIAS',
  version VARCHAR(16) NOT NULL COMMENT 'v13',
  version_no INT UNSIGNED NOT NULL COMMENT '数值排序，避免 v10 < v9',
  status VARCHAR(12) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT / PUBLISHED / ARCHIVED',
  rule_count INT UNSIGNED NOT NULL DEFAULT 0,
  note VARCHAR(255) NULL,
  snapshot JSON NULL COMMENT '发布时规则快照，供回滚使用',
  diff JSON NULL COMMENT '新增/移除规则，供 diff 展示',
  created_by_admin_id BIGINT UNSIGNED NULL,
  published_by_admin_id BIGINT UNSIGNED NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  published_at DATETIME(3) NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_rule_type_version (rule_type, version),
  KEY idx_rule_type_status (rule_type, status, version_no DESC),
  CONSTRAINT ck_rule_type CHECK (rule_type IN ('JOB_FAMILY', 'SKILL_ALIAS')),
  CONSTRAINT ck_rule_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
  CONSTRAINT fk_rv_created_admin FOREIGN KEY (created_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL,
  CONSTRAINT fk_rv_published_admin FOREIGN KEY (published_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 2.1 给 v1.8 的规则行补版本归属
-- 迁移期允许 NULL 以便回填；新写入必须带 rule_version_id。
ALTER TABLE job_family_rules
  ADD COLUMN rule_version_id BIGINT UNSIGNED NULL AFTER version_no,
  ADD KEY idx_jf_rule_version (rule_version_id),
  ADD CONSTRAINT fk_jf_rule_version FOREIGN KEY (rule_version_id) REFERENCES rule_versions(id) ON DELETE RESTRICT;

ALTER TABLE skill_alias_rules
  ADD COLUMN rule_version_id BIGINT UNSIGNED NULL AFTER version_no,
  ADD KEY idx_sa_rule_version (rule_version_id),
  ADD CONSTRAINT fk_sa_rule_version FOREIGN KEY (rule_version_id) REFERENCES rule_versions(id) ON DELETE RESTRICT;

-- 2.2 从 v1.8 已有规则回填版本头（空表时无操作）
INSERT IGNORE INTO rule_versions (rule_type, version, version_no, status, rule_count, created_at)
SELECT 'JOB_FAMILY', version, MAX(version_no), 'ARCHIVED', COUNT(*), MIN(created_at)
FROM job_family_rules
GROUP BY version;

INSERT IGNORE INTO rule_versions (rule_type, version, version_no, status, rule_count, created_at)
SELECT 'SKILL_ALIAS', version, MAX(version_no), 'ARCHIVED', COUNT(*), MIN(created_at)
FROM skill_alias_rules
GROUP BY version;

-- 2.3 每类最新版本标记为 PUBLISHED
UPDATE rule_versions rv
JOIN (
  SELECT rule_type, MAX(version_no) AS max_no
  FROM rule_versions
  GROUP BY rule_type
) latest ON latest.rule_type = rv.rule_type AND latest.max_no = rv.version_no
SET rv.status = 'PUBLISHED',
    rv.published_at = COALESCE(rv.published_at, CURRENT_TIMESTAMP(3));

-- 2.4 回填规则行的 rule_version_id
UPDATE job_family_rules r
JOIN rule_versions rv ON rv.rule_type = 'JOB_FAMILY' AND rv.version = r.version
SET r.rule_version_id = rv.id;

UPDATE skill_alias_rules r
JOIN rule_versions rv ON rv.rule_type = 'SKILL_ALIAS' AND rv.version = r.version
SET r.rule_version_id = rv.id;

-- ============================================================
-- 3. 数据权利工单
-- ============================================================

-- 3.1 导出复用 v1.8 exports，补交付与管理字段
-- user_id 改为可空：用户清理后保留脱敏导出工单，管理员仍能看到历史与最终状态
ALTER TABLE exports DROP FOREIGN KEY fk_exp_user;

ALTER TABLE exports
  MODIFY COLUMN user_id BIGINT UNSIGNED NULL COMMENT '用户清理后置空，保留脱敏工单',
  MODIFY COLUMN format VARCHAR(8) NOT NULL DEFAULT 'JSON' COMMENT 'JSON / CSV',
  MODIFY COLUMN status VARCHAR(12) NOT NULL DEFAULT 'PENDING'
    COMMENT 'PENDING / RUNNING / DONE / DELIVERED / FAILED / EXPIRED',
  ADD COLUMN delivered_at DATETIME(3) NULL AFTER expires_at,
  ADD COLUMN requested_by_admin_id BIGINT UNSIGNED NULL,
  ADD KEY idx_export_status_time (status, created_at DESC),
  ADD KEY idx_export_admin_time (requested_by_admin_id, created_at DESC),
  ADD CONSTRAINT fk_export_admin FOREIGN KEY (requested_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL;

ALTER TABLE exports
  ADD CONSTRAINT fk_exp_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL;

-- 3.2 deletion_requests
CREATE TABLE IF NOT EXISTS deletion_requests (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NULL COMMENT '用户清理后置空，保留脱敏工单与最终状态',
  status VARCHAR(16) NOT NULL DEFAULT 'COOLING' COMMENT 'COOLING / PURGE_QUEUED / PURGED / CANCELED',
  reason VARCHAR(255) NULL,
  requested_by_admin_id BIGINT UNSIGNED NULL,
  purge_at DATETIME(3) NOT NULL COMMENT '冷静期结束时间，必须 >= created_at + 7 天',
  processed_by_admin_id BIGINT UNSIGNED NULL,
  processed_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_del_user_time (user_id, created_at DESC),
  KEY idx_del_status_purge (status, purge_at),
  CONSTRAINT ck_del_status CHECK (status IN ('COOLING', 'PURGE_QUEUED', 'PURGED', 'CANCELED')),
  CONSTRAINT ck_del_purge_window CHECK (purge_at >= DATE_ADD(created_at, INTERVAL 7 DAY)),
  CONSTRAINT fk_del_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE SET NULL,
  CONSTRAINT fk_del_requested_admin FOREIGN KEY (requested_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL,
  CONSTRAINT fk_del_processed_admin FOREIGN KEY (processed_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 3.3 清理流程：保留脱敏工单与导出记录，并在删除时再次校验冷静期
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

  -- 用户表与删除工单表的冷静期都必须到期，缺失工单也不允许清理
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
  DELETE FROM notification_consents WHERE user_id = p_user_id;
  DELETE FROM reminder_settings WHERE user_id = p_user_id;

  -- 导出记录保留为脱敏工单，只清空用户关联与文件位置
  UPDATE exports SET user_id = NULL, file_key = NULL WHERE user_id = p_user_id;

  -- 删除工单保留最终状态，管理员仍可查看清理历史
  UPDATE deletion_requests
  SET user_id = NULL,
      status = 'PURGED',
      processed_at = COALESCE(processed_at, CURRENT_TIMESTAMP(3))
  WHERE user_id = p_user_id;

  -- 审计日志保留但匿名化：user_id 置 0，动作与资源 id 仍可追溯
  UPDATE audit_logs SET user_id = 0 WHERE user_id = p_user_id;
  -- 分析日志是过程数据，注销后直接删除，不留用户维度痕迹
  DELETE FROM analyzer_logs WHERE user_id = p_user_id;
  DELETE FROM users WHERE id = p_user_id;
  COMMIT;
END$$
DELIMITER ;

-- ============================================================
-- 4. 系统设置
-- ============================================================

CREATE TABLE IF NOT EXISTS system_settings (
  setting_key VARCHAR(64) NOT NULL COMMENT 'feature.flags / model.config / retention.policy',
  setting_value JSON NOT NULL,
  description VARCHAR(255) NULL,
  updated_by_admin_id BIGINT UNSIGNED NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (setting_key),
  KEY idx_setting_admin (updated_by_admin_id),
  CONSTRAINT fk_setting_admin FOREIGN KEY (updated_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ============================================================
-- 5. 用户、匹配、审计、分析日志的管理端字段
-- ============================================================

-- 5.1 users：管理端禁用状态
ALTER TABLE users
  MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
    COMMENT 'ACTIVE / DISABLED / PENDING_DELETE / DELETED',
  ADD COLUMN disabled_at DATETIME(3) NULL AFTER status,
  ADD COLUMN disabled_reason VARCHAR(128) NULL,
  ADD COLUMN disabled_by_admin_id BIGINT UNSIGNED NULL,
  ADD KEY idx_user_status_time (status, created_at DESC),
  ADD KEY idx_user_disabled_admin (disabled_by_admin_id),
  ADD CONSTRAINT fk_users_disabled_admin FOREIGN KEY (disabled_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL;

-- 5.2 match_reports：人工复核
ALTER TABLE match_reports
  ADD COLUMN review_status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / REVIEWED / FLAGGED' AFTER engine_version,
  ADD COLUMN reviewed_by_admin_id BIGINT UNSIGNED NULL,
  ADD COLUMN reviewed_at DATETIME(3) NULL,
  ADD COLUMN review_note VARCHAR(255) NULL,
  ADD KEY idx_report_review (review_status, created_at DESC),
  ADD KEY idx_report_review_admin (reviewed_by_admin_id, reviewed_at),
  ADD CONSTRAINT ck_report_review_status CHECK (review_status IN ('PENDING', 'REVIEWED', 'FLAGGED')),
  ADD CONSTRAINT fk_report_review_admin FOREIGN KEY (reviewed_by_admin_id) REFERENCES admin_users(id) ON DELETE SET NULL;

-- 5.3 audit_logs：管理员操作、request_id、IP、结果
ALTER TABLE audit_logs
  MODIFY COLUMN user_id BIGINT UNSIGNED NULL COMMENT '系统/管理员动作可为空',
  MODIFY COLUMN actor_type VARCHAR(8) NOT NULL DEFAULT 'USER' COMMENT 'USER / ADMIN / SYSTEM',
  ADD COLUMN admin_id BIGINT UNSIGNED NULL AFTER user_id,
  ADD COLUMN admin_role VARCHAR(32) NULL,
  ADD COLUMN request_id VARCHAR(64) NULL AFTER resource_id,
  ADD COLUMN ip VARCHAR(45) NULL,
  ADD COLUMN result VARCHAR(12) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS / DENIED / FAILED',
  ADD KEY idx_audit_admin_time (admin_id, created_at DESC),
  ADD KEY idx_audit_request (request_id),
  ADD KEY idx_audit_result_time (result, created_at DESC),
  ADD CONSTRAINT ck_audit_actor CHECK (actor_type IN ('USER', 'ADMIN', 'SYSTEM')),
  ADD CONSTRAINT ck_audit_result CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
  ADD CONSTRAINT fk_audit_admin FOREIGN KEY (admin_id) REFERENCES admin_users(id) ON DELETE SET NULL;

-- 5.4 analyzer_logs：解析任务管理所需成本、重试与幂等键
ALTER TABLE analyzer_logs
  ADD COLUMN cost_cny DECIMAL(10,4) NULL AFTER error_type,
  ADD COLUMN retry_count TINYINT UNSIGNED NOT NULL DEFAULT 0,
  ADD COLUMN parse_task_id VARCHAR(32) NULL,
  ADD COLUMN request_id VARCHAR(64) NULL,
  ADD KEY idx_analyzer_task (parse_task_id),
  ADD KEY idx_analyzer_request (request_id),
  ADD KEY idx_analyzer_mode_time (mode, created_at DESC);

-- ============================================================
-- 6. 角色、权限与系统设置种子
-- ============================================================

INSERT IGNORE INTO admin_roles (code, name, description) VALUES
  ('OPS_ADMIN', '运营管理员', '可管理用户状态、解析重试、匹配复核、规则发布、工单和设置'),
  ('OPS_VIEWER', '运营只读', '只读查看用户、解析、匹配、规则、审计、工单和设置'),
  ('SECURITY_AUDITOR', '安全审计', '只读审计日志、导出审计和查看数据工单，不处理业务状态');

INSERT IGNORE INTO admin_permissions (code, description) VALUES
  ('user.read', '查看用户脱敏信息'),
  ('user.status', '禁用/启用用户'),
  ('user.export', '创建用户导出工单'),
  ('user.delete', '创建用户删除工单'),
  ('parse.read', '查看解析任务'),
  ('parse.retry', '重试解析任务'),
  ('parse.rule', '切换规则模式'),
  ('match.read', '查看匹配报告元数据'),
  ('match.review', '复核/标记匹配报告'),
  ('rule.read', '查看规则版本'),
  ('rule.write', '创建规则草稿'),
  ('rule.publish', '发布规则版本'),
  ('rule.rollback', '回滚规则版本'),
  ('audit.read', '查看审计日志'),
  ('audit.export', '导出审计日志'),
  ('request.read', '查看数据工单'),
  ('request.process', '处理导出/删除工单'),
  ('settings.read', '查看系统设置'),
  ('settings.update', '修改系统设置'),
  ('admin.read', '查看管理员与角色'),
  ('admin.manage', '管理管理员与角色'),
  ('assistant.use', '使用管理端 AI 助手');

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
CROSS JOIN admin_permissions p
WHERE r.code = 'OPS_ADMIN';

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
CROSS JOIN admin_permissions p
WHERE r.code = 'OPS_VIEWER'
  AND p.code IN ('user.read', 'parse.read', 'match.read', 'rule.read', 'audit.read', 'request.read', 'settings.read', 'admin.read', 'assistant.use');

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
CROSS JOIN admin_permissions p
WHERE r.code = 'SECURITY_AUDITOR'
  AND p.code IN ('user.read', 'audit.read', 'audit.export', 'request.read', 'settings.read');

INSERT IGNORE INTO system_settings (setting_key, setting_value, description) VALUES
  ('feature.flags', JSON_OBJECT(
    'externalParse', TRUE,
    'wechatPush', TRUE,
    'autoRetry', TRUE,
    'purgeJob', TRUE,
    'manualReview', TRUE
  ), '全局功能开关；关闭外部解析后所有解析切规则模式'),
  ('model.config', JSON_OBJECT(
    'provider', '外部模型 A',
    'region', 'cn-east-1',
    'dailyBudgetCny', 200,
    'timeoutSeconds', 120,
    'fallback', 'RULE'
  ), '模型供应商、预算、超时与降级策略'),
  ('retention.policy', JSON_OBJECT(
    'auditDays', 730,
    'analyzerDays', 30,
    'backupDays', 30
  ), '审计、分析日志和备份保留天数');

SET FOREIGN_KEY_CHECKS = 1;

-- ============================================================
-- 7. 上线前检查
-- ============================================================
-- 1) 必须通过受控初始化流程创建第一个 admin_users，禁止在迁移里写明文密码。
-- 2) admin.html 的 mock 状态需映射到本文件字段：users.status、match_reports.review_status、
--    exports.status（READY 对应 DONE）、deletion_requests.status。
-- 3) 管理端接口全部要求 admin scope；用户端 bearer token 不能访问 /admin/*。
-- 4) audit_logs 不记录简历、JD 或模型请求全文；meta 只允许存资源 ID、计数、错误类型和脱敏摘要。
-- 5) users.purge_at 与 deletion_requests.purge_at 都必须到期；缺一不可，提前清理返回 40905。
