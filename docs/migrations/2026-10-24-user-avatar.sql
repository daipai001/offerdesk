-- 用户资料：头像地址（相对路径 /media/avatars/...）
ALTER TABLE users ADD COLUMN avatar_url VARCHAR(512) NULL AFTER nickname;
