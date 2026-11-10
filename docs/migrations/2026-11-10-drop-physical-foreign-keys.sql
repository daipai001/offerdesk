-- 2026-11-10: 移除所有物理外键，改为应用层归属校验 + 定期孤儿数据检查。
-- 说明：
--   1. 只删除 FOREIGN KEY 约束，不删除字段，也不删除已有索引；
--   2. 脚本通过 information_schema 动态发现约束，重复执行安全；
--   3. 新库先执行基础 schema 再执行本迁移，最终同样不保留物理外键。
USE offerdesk;

DROP PROCEDURE IF EXISTS drop_all_physical_foreign_keys;

DELIMITER //
CREATE PROCEDURE drop_all_physical_foreign_keys()
BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE fk_table VARCHAR(64);
    DECLARE fk_name VARCHAR(64);
    DECLARE fk_cursor CURSOR FOR
        SELECT TABLE_NAME, CONSTRAINT_NAME
        FROM information_schema.REFERENTIAL_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE();
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;

    OPEN fk_cursor;
    drop_loop: LOOP
        FETCH fk_cursor INTO fk_table, fk_name;
        IF done = 1 THEN
            LEAVE drop_loop;
        END IF;
        SET @ddl = CONCAT('ALTER TABLE `', REPLACE(fk_table, '`', '``'),
                          '` DROP FOREIGN KEY `', REPLACE(fk_name, '`', '``'), '`');
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END LOOP;
    CLOSE fk_cursor;
END//
DELIMITER ;

CALL drop_all_physical_foreign_keys();
DROP PROCEDURE drop_all_physical_foreign_keys;
