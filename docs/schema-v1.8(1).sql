-- OfferDesk schema v1.8.1  (MySQL 8.0.16+)
-- 对齐：PRD v0.3.8 / 接口文档 v1.8.1 / OpenAPI 1.8.1 / 原型 v1.2.1（42 屏）
-- v1.8 修正（相对 v1.7）：
--   1) job_sources 补 user_id（与「每张用户数据表带 user_id」原则一致）
--   2) job_requirements.source_id 置空时强制 source_span 同时为空
--   3) jobs.jd_raw 允许 NULL（纯截图来源没有文本），并约定 OCR 文本写入 job_sources.ocr_text
--   4) 词典加 version_no（避免 v10 < v9 的字符串排序）
--   5) 不设 application.DRAFT：未投递只有 jobs.decision（STASHED），真投才建 application
--   6) 明确默认简历版本切换顺序（见文件末尾注释）
--   7) 任务幂等键格式固定，见文件末尾注释
--   8) jobs 增加 decision/stash_at（原型 p05d 暂存列表）
--   9) 新增 exports 表（原型 p10c/p10d 需要进度、结果与重试）
--  10) 关键关系改复合外键 (id, user_id)，跨用户组合写不进去
--  11) daily_limit 收窄为 1–2，与 PRD 每日 2 条上限一致
--  12) NO_RESPONSE 不是终态：允许人工重新激活为 APPLIED
--  13) job_requirements 补 user_id；全部跨表引用改复合外键
--  14) reminder_settings.channels → wechat_enabled
--  15) report_id 必须来自同一岗位、source_id 必须属于同一岗位（三元复合外键）
--  16) 新增 resume_imports / resume_optimizations，支持整份简历解析和岗位定制版本追溯
-- 执行顺序：先建表，再跑末尾的 ALTER。

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- 1 users
CREATE TABLE users (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  openid VARCHAR(64) NULL,
  unionid VARCHAR(64) NULL,
  nickname VARCHAR(64) NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  agreement_version VARCHAR(32) NULL,
  purge_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_openid (openid),
  KEY idx_status_purge (status, purge_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 2 jobs
CREATE TABLE jobs (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  company VARCHAR(128) NULL,
  company_norm VARCHAR(128) NULL,
  title VARCHAR(200) NULL,
  title_norm VARCHAR(200) NULL,
  city VARCHAR(64) NULL,
  salary_range VARCHAR(64) NULL,
  deadline DATETIME(3) NULL,
  channel VARCHAR(16) NOT NULL DEFAULT 'OTHER',
  source_url VARCHAR(512) NULL,
  jd_raw MEDIUMTEXT NULL COMMENT '主来源文本；纯截图导入时为 NULL，文本在 job_sources.ocr_text',
  job_family VARCHAR(32) NULL,
  decision VARCHAR(12) NOT NULL DEFAULT 'UNDECIDED' COMMENT 'UNDECIDED / STASHED / APPLIED / ABANDONED（暂存见 p05d）',
  stash_at DATETIME(3) NULL,
  dedupe_hash CHAR(40) NULL,
  parse_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  parse_engine VARCHAR(8) NULL,
  avg_confidence DECIMAL(5,4) NULL,
  parse_progress TINYINT UNSIGNED NOT NULL DEFAULT 0,
  parse_task_id VARCHAR(32) NULL,
  duplicate_of BIGINT UNSIGNED NULL,
  duplicate_status VARCHAR(10) NULL COMMENT 'PENDING / MERGED / DISMISSED',
  archive_reason VARCHAR(16) NULL,
  archived_at DATETIME(3) NULL,
  version INT UNSIGNED NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  KEY idx_user_created (user_id, created_at DESC),
  KEY idx_user_dedupe (user_id, dedupe_hash),
  KEY idx_user_family (user_id, job_family),
  KEY idx_user_decision (user_id, decision, stash_at DESC),
  KEY idx_duplicate (user_id, duplicate_status),
  CONSTRAINT fk_jobs_user FOREIGN KEY (user_id) REFERENCES users(id),
  FULLTEXT KEY ft_title (title, company) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 3 job_sources
CREATE TABLE job_sources (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL COMMENT 'v1.3：冗余，用于索引层隔离',
  job_id BIGINT UNSIGNED NOT NULL,
  source_type VARCHAR(16) NOT NULL COMMENT 'TEXT / LINK / SCREENSHOT',
  source_url VARCHAR(512) NULL,
  raw_text MEDIUMTEXT NULL,
  screenshot_key VARCHAR(512) NULL,
  ocr_text MEDIUMTEXT NULL,
  content_hash CHAR(64) NOT NULL,
  captured_at DATETIME(3) NOT NULL,
  is_primary TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  UNIQUE KEY uk_id_job_user (id, job_id, user_id),
  UNIQUE KEY uk_job_source_hash (job_id, content_hash),
  KEY idx_job_time (job_id, captured_at DESC),
  KEY idx_user_job (user_id, job_id),
  CONSTRAINT fk_source_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_source_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 4 job_requirements
CREATE TABLE job_requirements (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL COMMENT '冗余岗位所有者，用于复合外键与索引隔离',
  job_id BIGINT UNSIGNED NOT NULL,
  source_id BIGINT UNSIGNED NULL,
  content VARCHAR(512) NOT NULL,
  req_type VARCHAR(16) NOT NULL DEFAULT 'SKILL',
  weight TINYINT UNSIGNED NOT NULL DEFAULT 3,
  confidence DECIMAL(5,4) NULL,
  source_start INT UNSIGNED NULL,
  source_end INT UNSIGNED NULL,
  sort_no SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_job_sort (job_id, sort_no),
  KEY idx_source (source_id),
  KEY idx_user_job (user_id, job_id),
  CONSTRAINT ck_weight CHECK (weight IN (1,3)),
  CONSTRAINT ck_span CHECK ((source_start IS NULL) = (source_end IS NULL)),
  CONSTRAINT ck_span_needs_source CHECK (source_id IS NOT NULL OR (source_start IS NULL AND source_end IS NULL)),
  CONSTRAINT fk_req_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 5 resume_items
CREATE TABLE resume_items (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  category VARCHAR(16) NOT NULL,
  title VARCHAR(200) NOT NULL,
  content TEXT NOT NULL,
  metrics VARCHAR(256) NULL,
  skill_tags JSON NULL,
  raw_tags JSON NULL,
  version INT UNSIGNED NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  KEY idx_user_cat (user_id, category, updated_at DESC),
  CONSTRAINT fk_ri_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 6 resume_versions
CREATE TABLE resume_versions (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(32) NOT NULL,
  item_snapshot JSON NOT NULL,
  is_default TINYINT(1) NOT NULL DEFAULT 0,
  default_user_id BIGINT UNSIGNED GENERATED ALWAYS AS (CASE WHEN is_default = 1 THEN user_id ELSE NULL END) STORED,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  UNIQUE KEY uk_user_name (user_id, name),
  UNIQUE KEY uk_user_default (default_user_id),
  CONSTRAINT fk_rv_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 6b resume_imports（P1：简历文件上传、异步解析与人工确认）
CREATE TABLE resume_imports (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  mime_type VARCHAR(128) NOT NULL,
  file_size BIGINT UNSIGNED NOT NULL,
  checksum CHAR(64) NOT NULL COMMENT 'SHA-256；用于查重与完整性校验',
  storage_key VARCHAR(512) NOT NULL COMMENT '私有对象存储中的原文件 key',
  raw_text_key VARCHAR(512) NULL COMMENT '加密后的派生纯文本 key；确认或过期后清理',
  agreement_version VARCHAR(32) NOT NULL COMMENT '用户同意的简历解析说明版本',
  status VARCHAR(20) NOT NULL DEFAULT 'UPLOADED' COMMENT 'UPLOADED/PARSING/REVIEW_REQUIRED/CONFIRMED/FAILED/EXPIRED',
  progress TINYINT UNSIGNED NOT NULL DEFAULT 0,
  parsed_snapshot JSON NULL COMMENT '候选项目、经历、技能及置信度，不写回报告',
  error_code VARCHAR(32) NULL,
  confirmed_version_id BIGINT UNSIGNED NULL,
  expires_at DATETIME(3) NOT NULL COMMENT '原文件与派生文本的最晚清理时间',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  confirmed_at DATETIME(3) NULL,
  deleted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  KEY idx_user_status_time (user_id, status, created_at DESC),
  KEY idx_user_checksum (user_id, checksum),
  KEY idx_expiry (status, expires_at),
  KEY idx_confirmed_version_user (confirmed_version_id, user_id),
  CONSTRAINT ck_resume_import_progress CHECK (progress <= 100),
  CONSTRAINT ck_resume_import_status CHECK (status IN ('UPLOADED','PARSING','REVIEW_REQUIRED','CONFIRMED','FAILED','EXPIRED')),
  CONSTRAINT fk_import_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_import_version_user FOREIGN KEY (confirmed_version_id, user_id) REFERENCES resume_versions(id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 7 applications
CREATE TABLE applications (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  job_id BIGINT UNSIGNED NOT NULL,
  resume_version_id BIGINT UNSIGNED NULL,
  current_status VARCHAR(20) NOT NULL DEFAULT 'APPLIED' COMMENT 'APPLIED/VIEWED/ASSESSMENT/TECH1/TECH2/HR/OFFER/ACCEPTED/DECLINED/REJECTED/WITHDRAWN/NO_RESPONSE',
  applied_at DATETIME(3) NOT NULL COMMENT '真实投递时间；未投递的岗位只有 jobs.decision，不建 application',
  status_changed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  match_score TINYINT UNSIGNED NULL,
  report_id BIGINT UNSIGNED NULL,
  drop_reason VARCHAR(64) NULL,
  version INT UNSIGNED NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  UNIQUE KEY uk_user_job (user_id, job_id),
  KEY idx_user_status (user_id, current_status, status_changed_at),
  KEY idx_user_applied (user_id, applied_at DESC),
  CONSTRAINT fk_app_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_app_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id),
  CONSTRAINT fk_app_rv_user FOREIGN KEY (resume_version_id, user_id) REFERENCES resume_versions(id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 8 application_events
CREATE TABLE application_events (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  application_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  seq INT UNSIGNED NOT NULL,
  event_type VARCHAR(24) NOT NULL,
  from_status VARCHAR(20) NULL,
  to_status VARCHAR(20) NULL,
  actor VARCHAR(8) NOT NULL DEFAULT 'USER',
  note VARCHAR(512) NULL,
  occurred_at DATETIME(3) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_app_seq (application_id, seq),
  KEY idx_app_time (application_id, occurred_at),
  KEY idx_user_type_time (user_id, event_type, occurred_at),
  CONSTRAINT fk_ev_app_user FOREIGN KEY (application_id, user_id) REFERENCES applications(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_ev_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 9 interviews
CREATE TABLE interviews (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  application_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  round VARCHAR(8) NOT NULL,
  seq TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '同轮次多场（交叉面/换部门重面）用 seq 区分',
  scheduled_at DATETIME(3) NULL,
  completed_at DATETIME(3) NULL,
  result VARCHAR(8) NOT NULL DEFAULT 'PENDING',
  note VARCHAR(512) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_app_round_seq (application_id, round, seq),
  KEY idx_completed (user_id, completed_at),
  CONSTRAINT fk_iv_app_user FOREIGN KEY (application_id, user_id) REFERENCES applications(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_iv_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 10 follow_up_tasks
CREATE TABLE follow_up_tasks (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  application_id BIGINT UNSIGNED NULL,
  job_id BIGINT UNSIGNED NULL,
  task_type VARCHAR(16) NOT NULL,
  plan_at DATETIME(3) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / DONE / SKIPPED / CANCELED / EXPIRED',
  done_at DATETIME(3) NULL,
  result VARCHAR(12) NULL,
  note VARCHAR(512) NULL,
  snooze_count TINYINT UNSIGNED NOT NULL DEFAULT 0,
  idempotency_key VARCHAR(128) NOT NULL COMMENT '格式见文件末尾',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_idem (idempotency_key),
  KEY idx_user_plan (user_id, status, plan_at),
  KEY idx_app_status (application_id, status),
  CONSTRAINT fk_task_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_task_app_user FOREIGN KEY (application_id, user_id) REFERENCES applications(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_task_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id) ON DELETE CASCADE,
  CONSTRAINT ck_task_resource CHECK (application_id IS NOT NULL OR job_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 11 notification_consents
CREATE TABLE notification_consents (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  channel VARCHAR(8) NOT NULL DEFAULT 'WECHAT',
  template_id VARCHAR(64) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'GRANTED' COMMENT 'GRANTED / DENIED / EXPIRED',
  quota INT UNSIGNED NOT NULL DEFAULT 0,
  authorized_at DATETIME(3) NULL,
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_channel_tpl (user_id, channel, template_id),
  CONSTRAINT fk_consent_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 12 match_reports
CREATE TABLE match_reports (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  job_id BIGINT UNSIGNED NOT NULL,
  resume_version_id BIGINT UNSIGNED NOT NULL,
  score TINYINT UNSIGNED NOT NULL,
  raw_score TINYINT UNSIGNED NOT NULL,
  capped TINYINT(1) NOT NULL DEFAULT 0,
  cap_score TINYINT UNSIGNED NULL,
  cap_reason VARCHAR(16) NULL,
  coverage_weighted DECIMAL(7,3) NOT NULL,
  coverage_total DECIMAL(7,3) NOT NULL,
  coverage_ratio DECIMAL(5,4) NOT NULL,
  gate_score DECIMAL(5,4) NOT NULL,
  items JSON NOT NULL,
  gaps JSON NULL,
  input_snapshot JSON NOT NULL,
  engine VARCHAR(8) NOT NULL,
  engine_version VARCHAR(16) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  UNIQUE KEY uk_id_job_user (id, job_id, user_id),
  KEY idx_job_time (job_id, created_at DESC),
  KEY idx_user_time (user_id, created_at DESC),
  CONSTRAINT fk_rep_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_rep_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT fk_rep_rv_user FOREIGN KEY (resume_version_id, user_id) REFERENCES resume_versions(id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 12b resume_optimizations（P1：岗位定制建议、采用结果与版本追溯）
CREATE TABLE resume_optimizations (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  job_id BIGINT UNSIGNED NOT NULL,
  report_id BIGINT UNSIGNED NOT NULL,
  source_resume_version_id BIGINT UNSIGNED NOT NULL,
  target_resume_version_id BIGINT UNSIGNED NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/READY/ACCEPTED/DISCARDED/FAILED',
  progress TINYINT UNSIGNED NOT NULL DEFAULT 0,
  suggestions JSON NOT NULL COMMENT '带 resume_item_id、evidence_item_ids 的单条改写建议',
  selected_suggestion_ids JSON NULL,
  input_snapshot JSON NOT NULL COMMENT '岗位、报告、来源版本和建议引擎输入快照',
  engine VARCHAR(8) NOT NULL COMMENT 'LLM/RULE',
  engine_version VARCHAR(16) NOT NULL,
  error_code VARCHAR(32) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  accepted_at DATETIME(3) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  KEY idx_user_created (user_id, created_at DESC),
  KEY idx_user_job_time (user_id, job_id, created_at DESC),
  KEY idx_job_user_time (job_id, user_id, created_at DESC),
  KEY idx_report_job_user (report_id, job_id, user_id),
  KEY idx_source_version_user (source_resume_version_id, user_id),
  KEY idx_target_version_user (target_resume_version_id, user_id),
  CONSTRAINT ck_resume_optimization_progress CHECK (progress <= 100),
  CONSTRAINT ck_resume_optimization_status CHECK (status IN ('PENDING','READY','ACCEPTED','DISCARDED','FAILED')),
  CONSTRAINT ck_resume_optimization_target CHECK (status <> 'ACCEPTED' OR target_resume_version_id IS NOT NULL),
  CONSTRAINT fk_opt_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_opt_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id),
  CONSTRAINT fk_opt_report_job_user FOREIGN KEY (report_id, job_id, user_id) REFERENCES match_reports(id, job_id, user_id),
  CONSTRAINT fk_opt_source_version_user FOREIGN KEY (source_resume_version_id, user_id) REFERENCES resume_versions(id, user_id),
  CONSTRAINT fk_opt_target_version_user FOREIGN KEY (target_resume_version_id, user_id) REFERENCES resume_versions(id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 13 analyzer_logs
CREATE TABLE analyzer_logs (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  target_type VARCHAR(12) NOT NULL,
  target_id BIGINT UNSIGNED NOT NULL,
  mode VARCHAR(8) NOT NULL,
  success TINYINT(1) NOT NULL DEFAULT 1,
  latency_ms INT UNSIGNED NOT NULL DEFAULT 0,
  tokens_in INT UNSIGNED NOT NULL DEFAULT 0,
  tokens_out INT UNSIGNED NOT NULL DEFAULT 0,
  error_type VARCHAR(32) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at),
  KEY idx_target (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 14 audit_logs
CREATE TABLE audit_logs (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  actor_type VARCHAR(8) NOT NULL DEFAULT 'USER',
  action VARCHAR(32) NOT NULL,
  resource_type VARCHAR(16) NOT NULL,
  resource_id BIGINT UNSIGNED NULL,
  meta JSON NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at),
  KEY idx_resource (resource_type, resource_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 15 reviews (P1)
CREATE TABLE reviews (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  application_id BIGINT UNSIGNED NOT NULL,
  user_id BIGINT UNSIGNED NOT NULL,
  round VARCHAR(8) NOT NULL,
  raw_text TEXT NOT NULL,
  summary JSON NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_app (application_id),
  KEY idx_user_time (user_id, created_at DESC),
  CONSTRAINT fk_review_app_user FOREIGN KEY (application_id, user_id) REFERENCES applications(id, user_id) ON DELETE CASCADE,
  CONSTRAINT fk_review_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 16 exports（异步导出：p10c 进度 / p10d 结果与重试）
CREATE TABLE exports (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  scope VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT 'ALL / JOBS / APPLICATIONS',
  format VARCHAR(8) NOT NULL DEFAULT 'JSON' COMMENT 'JSON / CSV',
  status VARCHAR(12) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / RUNNING / DONE / FAILED / EXPIRED',
  progress TINYINT UNSIGNED NOT NULL DEFAULT 0,
  file_key VARCHAR(512) NULL,
  row_count INT UNSIGNED NULL,
  error_type VARCHAR(32) NULL,
  expires_at DATETIME(3) NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC),
  KEY idx_status (status, created_at),
  CONSTRAINT fk_exp_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 17 reminder_settings（原型 p10-me 的提醒开关、免打扰与每日上限）
CREATE TABLE reminder_settings (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  deadline_hours SMALLINT UNSIGNED NOT NULL DEFAULT 48 COMMENT '截止前多少小时提醒；0=关闭',
  silent_days SMALLINT UNSIGNED NOT NULL DEFAULT 7 COMMENT '投递后多少天无进展提醒；0=关闭',
  no_response_days SMALLINT UNSIGNED NOT NULL DEFAULT 21 COMMENT '多少天无回应提醒确认；0=关闭',
  thanks_hours SMALLINT UNSIGNED NOT NULL DEFAULT 2 COMMENT '面试完成后多少小时提醒感谢信；0=关闭',
  review_hour TINYINT UNSIGNED NOT NULL DEFAULT 9 COMMENT '复盘提醒的整点（0-23）',
  daily_limit TINYINT UNSIGNED NOT NULL DEFAULT 2 COMMENT '每日推送上限（1-2，与 PRD 一致）',
  quiet_start TINYINT UNSIGNED NOT NULL DEFAULT 22 COMMENT '免打扰开始小时',
  quiet_end TINYINT UNSIGNED NOT NULL DEFAULT 8 COMMENT '免打扰结束小时',
  wechat_enabled TINYINT(1) NOT NULL DEFAULT 1 COMMENT '站内渠道恒开；此列只控制微信推送',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id),
  CONSTRAINT fk_rs_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT ck_daily CHECK (daily_limit BETWEEN 1 AND 2),
  CONSTRAINT ck_quiet CHECK (quiet_start BETWEEN 0 AND 23 AND quiet_end BETWEEN 0 AND 23),
  CONSTRAINT ck_wechat CHECK (wechat_enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 18 job_family_rules (config)
CREATE TABLE job_family_rules (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  family VARCHAR(32) NOT NULL,
  parent_family VARCHAR(32) NULL,
  keywords JSON NOT NULL,
  version VARCHAR(16) NOT NULL,
  version_no INT UNSIGNED NOT NULL COMMENT 'v1.3：用于排序取最新，避免 v10 < v9',
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_family_ver (family, version),
  KEY idx_family_latest (family, version_no DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 19 skill_alias_rules (config)
CREATE TABLE skill_alias_rules (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  canonical_skill VARCHAR(64) NOT NULL,
  alias VARCHAR(64) NOT NULL,
  normalized_alias VARCHAR(64) NOT NULL,
  version VARCHAR(16) NOT NULL,
  version_no INT UNSIGNED NOT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_alias_ver (normalized_alias, version),
  KEY idx_alias_latest (normalized_alias, version_no DESC),
  KEY idx_enabled (enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 跨表外键（依赖后建表）
ALTER TABLE job_requirements
  ADD CONSTRAINT fk_req_source_job FOREIGN KEY (source_id, job_id, user_id) REFERENCES job_sources(id, job_id, user_id) ON DELETE RESTRICT;

ALTER TABLE applications
  ADD CONSTRAINT fk_app_report_job FOREIGN KEY (report_id, job_id, user_id) REFERENCES match_reports(id, job_id, user_id) ON DELETE RESTRICT;

SET FOREIGN_KEY_CHECKS = 1;

-- ============================================================
-- 实现约定（不入 DDL，但必须照做）
-- ============================================================
-- 1) 默认简历版本切换（应用层，同一事务，顺序不能反）：
--    UPDATE resume_versions SET is_default = 0 WHERE user_id = ? AND is_default = 1;
--    UPDATE resume_versions SET is_default = 1 WHERE id = ? AND user_id = ?;
--    反过来执行会撞 uk_user_default。
--
-- 2) 任务幂等键格式（必须完全一致，否则唯一索引失效）：
--    {user_id}:{APPLICATION|JOB}:{resource_id}:{task_type}:{YYYY-MM-DD}
--    例：1024:APPLICATION:771:SILENT_7D:2026-10-20
--    顺延只改 plan_at，不改 key；新一次同类型任务用新的日期生成新 key。
--
-- 3) source_id 被删除时（合并/清理）：同事务把该要求的 source_start/source_end 置 NULL，
--    否则触发 ck_span_needs_source。
--
-- 4) 岗位决策与投递的同步（同一事务）：
--    创建 application 时 jobs.decision: STASHED/UNDECIDED -> APPLIED；
--    删除 application 时 jobs.decision 回到 UNDECIDED（不自动回 STASHED）。
--
-- 4b) 删除来源 / 报告前，服务端必须在同一事务里先清空引用：
--     删除 job_sources → UPDATE job_requirements SET source_id=NULL, source_start=NULL, source_end=NULL WHERE source_id=?;
--     删除 match_reports → UPDATE applications SET report_id=NULL WHERE report_id=?;
--     这两条外键用 RESTRICT 而不是 SET NULL，因为外键里含 NOT NULL 的 job_id/user_id，SET NULL 会建表失败。
--
-- 5) 解析超时：超过 120s 置 parse_status=FAILED、analyzer_logs.error_type=TIMEOUT，
--    客户端可重试且不重复计费（parse_task_id 幂等）。
--
-- 6) 注销 purge 必须按依赖顺序删除，不能直接 DELETE FROM users（多数 user_id 外键是 RESTRICT）。
--    已提供存储过程 purge_user(user_id)：业务数据物理删除，audit_logs 匿名化（user_id=0），
--    analyzer_logs 直接删除；应用层调用它而不是自己拼删除顺序。

DELIMITER $$
CREATE PROCEDURE purge_user(IN p_user_id BIGINT UNSIGNED)
BEGIN
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;
  DELETE FROM follow_up_tasks WHERE user_id = p_user_id;
  DELETE FROM application_events WHERE user_id = p_user_id;
  DELETE FROM interviews WHERE user_id = p_user_id;
  DELETE FROM reviews WHERE user_id = p_user_id;
  DELETE FROM applications WHERE user_id = p_user_id;
  DELETE FROM job_requirements WHERE user_id = p_user_id;
  DELETE FROM job_sources WHERE user_id = p_user_id;
  -- 先清理依赖报告、岗位和简历版本的优化与导入记录
  DELETE FROM resume_optimizations WHERE user_id = p_user_id;
  DELETE FROM resume_imports WHERE user_id = p_user_id;
  DELETE FROM match_reports WHERE user_id = p_user_id;
  DELETE FROM jobs WHERE user_id = p_user_id;
  DELETE FROM resume_versions WHERE user_id = p_user_id;
  DELETE FROM resume_items WHERE user_id = p_user_id;
  DELETE FROM exports WHERE user_id = p_user_id;
  DELETE FROM notification_consents WHERE user_id = p_user_id;
  DELETE FROM reminder_settings WHERE user_id = p_user_id;
  -- 审计日志保留但匿名化：user_id 置 0，动作与资源 id 仍可追溯
  UPDATE audit_logs SET user_id = 0 WHERE user_id = p_user_id;
  -- 分析日志是过程数据，注销后直接删除，不留用户维度痕迹
  DELETE FROM analyzer_logs WHERE user_id = p_user_id;
  DELETE FROM users WHERE id = p_user_id;
  COMMIT;
END$$
DELIMITER ;
