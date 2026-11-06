-- 创建/恢复专用语料导入账号。
-- 该账号只用于通过 import-career-corpus.js 导入真实 JD，
-- 公共岗位库仍只保存去标识化统计，不保存 user_id、岗位 id 或原始 JD。
INSERT INTO users (openid, nickname, city, ai_consent, desensitize_before_parse, status)
VALUES ('offerdesk-corpus', '职业语料导入', NULL, 0, 1, 'ACTIVE')
ON DUPLICATE KEY UPDATE status = 'ACTIVE', ai_consent = 0;

SELECT id, openid, nickname, status
FROM users
WHERE openid = 'offerdesk-corpus';
