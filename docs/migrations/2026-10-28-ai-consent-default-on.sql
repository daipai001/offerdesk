-- 新账号默认开启外部 AI 解析。
-- 登录页隐私说明已同步告知：简历/JD 脱敏后可能发送给外部模型，可在「我的 → 数据与隐私」随时关闭。
ALTER TABLE users MODIFY COLUMN ai_consent TINYINT(1) NOT NULL DEFAULT 1;
