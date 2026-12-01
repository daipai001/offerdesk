-- 管理端删除工单记录撤销时应恢复的用户状态。
-- 之前统一恢复 ACTIVE，会把原本禁用的账号误启用。
ALTER TABLE deletion_requests
  ADD COLUMN previous_user_status VARCHAR(20) NULL
  COMMENT '创建工单前的 users.status；撤销时恢复 ACTIVE / DISABLED' AFTER reason;

UPDATE deletion_requests
SET previous_user_status = 'ACTIVE'
WHERE previous_user_status IS NULL;
