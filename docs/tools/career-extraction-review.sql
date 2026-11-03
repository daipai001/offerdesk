-- 岗位能力抽取人工核对导出。
-- 用法：
--   mysql --user=root --password=*** --database=offerdesk --default-character-set=utf8mb4 --batch < docs/tools/career-extraction-review.sql
--
-- 结果可直接导入 Excel；重点核对：
--   1) 要求项里没有提到的能力是否被抽出（多抽）；
--   2) 明显提到的能力是否漏抽；
--   3) 必须/加分是否合理；
--   4) 同一能力是否来自错误的要求项。

SELECT
    e.job_id,
    j.title AS job_title,
    e.requirement_id,
    r.content AS requirement_content,
    c.code AS capability_code,
    c.name AS capability_name,
    CASE e.importance WHEN 3 THEN '必须' ELSE '加分' END AS importance_text,
    e.confidence,
    e.source
FROM job_capability_extractions e
JOIN jobs j ON j.id = e.job_id
JOIN capability_taxonomy c ON c.id = e.capability_id
LEFT JOIN job_requirements r ON r.id = e.requirement_id
WHERE j.deleted_at IS NULL
ORDER BY e.job_id, r.sort_no, c.name;

-- 汇总：每个岗位的要求项数、抽取行数、去重能力数
SELECT
    j.id AS job_id,
    j.title AS job_title,
    (SELECT COUNT(*) FROM job_requirements r WHERE r.job_id = j.id) AS requirement_count,
    COUNT(e.id) AS extraction_rows,
    COUNT(DISTINCT e.capability_id) AS distinct_capabilities
FROM jobs j
LEFT JOIN job_capability_extractions e ON e.job_id = j.id
WHERE j.parse_status = 'PARSED' AND j.deleted_at IS NULL
GROUP BY j.id, j.title
ORDER BY j.id;
