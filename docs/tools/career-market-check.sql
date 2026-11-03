-- 公共岗位能力库数据质量与隐私自查。
-- 用法：
--   mysql --user=root --password=*** --database=offerdesk --default-character-set=utf8mb4 < docs/tools/career-market-check.sql
--
-- 所有查询都只读。结果应重点关注：
--   1) privacy_columns 返回 0 行；
--   2) duplicate_source_hash 返回 0；
--   3) cluster_count_mismatch 返回 0；
--   4) orphan_samples 返回 0；
--   5) invalid_capability_stats 返回 0。

-- 1. 公共表不能出现用户关联或原始文本列
SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name IN ('job_title_clusters', 'job_market_samples',
                     'job_market_sample_capabilities', 'job_cluster_capabilities')
  AND column_name IN ('user_id', 'jd_raw', 'raw_text', 'raw_jd', 'phone', 'email',
                      'openid', 'unionid', 'note');
-- 期望：0 行

-- 2. 同一 source_hash 只能有一个公共样本
SELECT source_hash, COUNT(*) AS duplicate_count
FROM job_market_samples
GROUP BY source_hash
HAVING COUNT(*) > 1;
-- 期望：0 行

-- 3. 标题簇 sample_count 必须等于该簇 ACTIVE 样本数
SELECT c.id, c.canonical_title, c.sample_count,
       (SELECT COUNT(*) FROM job_market_samples m
        WHERE m.cluster_id = c.id AND m.status = 'ACTIVE') AS actual_active
FROM job_title_clusters c
WHERE c.sample_count <> (
    SELECT COUNT(*) FROM job_market_samples m
    WHERE m.cluster_id = c.id AND m.status = 'ACTIVE'
);
-- 期望：0 行

-- 4. 样本不能指向不存在的标题簇
SELECT m.id, m.cluster_id
FROM job_market_samples m
LEFT JOIN job_title_clusters c ON c.id = m.cluster_id
WHERE c.id IS NULL;
-- 期望：0 行

-- 5. 能力统计必须落在合理区间
SELECT cluster_id, capability_id, sample_count, must_count, frequency, importance_avg, tier
FROM job_cluster_capabilities
WHERE frequency < 0 OR frequency > 1
   OR must_count < 0 OR must_count > sample_count
   OR importance_avg < 0 OR importance_avg > 3
   OR tier NOT IN ('CORE', 'IMPORTANT', 'UNIQUE');
-- 期望：0 行

-- 6. 公共库概览（只作运营参考）
SELECT
    (SELECT COUNT(*) FROM job_title_clusters WHERE status = 'ACTIVE') AS active_clusters,
    (SELECT COUNT(*) FROM job_market_samples WHERE status = 'ACTIVE') AS active_samples,
    (SELECT COUNT(*) FROM job_market_samples WHERE status = 'EXCLUDED') AS excluded_samples,
    (SELECT COUNT(*) FROM job_cluster_capabilities) AS cluster_capabilities;
