-- 职业方向三组背景验收数据。
-- 仅用于本地/测试环境，账号和简历使用 9101–9103 固定 ID，可重复执行。
-- 用法：
--   mysql --user=root --password=*** --database=offerdesk --default-character-set=utf8mb4 < docs/tools/seed-career-eval.sql
-- 验收：
--   node docs/tools/career-eval-check.js
-- 清理：
--   mysql ... < docs/tools/seed-career-eval.sql 之前执行 DELETE 部分，或直接删除 9101–9103 用户。

SET NAMES utf8mb4;

DELETE FROM user_capability_evidence WHERE user_id IN (9101, 9102, 9103);
DELETE FROM user_capability_snapshots WHERE user_id IN (9101, 9102, 9103);
DELETE FROM user_capability_overrides WHERE user_id IN (9101, 9102, 9103);
DELETE FROM career_direction_feedback WHERE user_id IN (9101, 9102, 9103);
DELETE FROM resume_items WHERE user_id IN (9101, 9102, 9103);
DELETE FROM resume_versions WHERE user_id IN (9101, 9102, 9103);
DELETE FROM resumes WHERE user_id IN (9101, 9102, 9103);
DELETE FROM user_profiles WHERE user_id IN (9101, 9102, 9103);
DELETE FROM users WHERE id IN (9101, 9102, 9103);

INSERT INTO users (id, openid, nickname, city, status)
VALUES
  (9101, 'eval_frontend_9101', '前端背景', '广州', 'ACTIVE'),
  (9102, 'eval_data_9102', '数据背景', '深圳', 'ACTIVE'),
  (9103, 'eval_product_9103', '产品背景', '广州', 'ACTIVE');

INSERT INTO resumes (id, user_id, name, is_current)
VALUES
  (9101, 9101, '前端简历', 1),
  (9102, 9102, '数据简历', 1),
  (9103, 9103, '产品简历', 1);

INSERT INTO resume_items (user_id, resume_id, category, title, content, metrics, skill_tags, raw_tags, version)
VALUES
  (9101, 9101, 'PROJECT', '校园生活小程序',
   '使用 Vue3、TypeScript、Vite 开发校园小程序，负责页面、状态管理和接口联调。',
   '首屏加载从 2.8s 降到 1.2s；包体积减少 40%',
   '["Vue3","TypeScript","JavaScript","HTML5","CSS3","Vite"]', '[]', 1),
  (9101, 9101, 'PROJECT', '组件库与工程化',
   '封装 React 组件库，配置 Webpack 与 CI/CD，支持多个业务线复用。',
   '复用组件 30+；构建时间缩短 35%',
   '["React","Webpack","CI/CD","Git"]', '[]', 1),
  (9101, 9101, 'SKILL', '前端技能清单',
   'JavaScript、TypeScript、Vue、React、HTML/CSS、小程序、Webpack、Git。',
   NULL,
   '["JavaScript","TypeScript","Vue","React","HTML5","CSS3","小程序"]', '[]', 1),

  (9102, 9102, 'PROJECT', '用户行为数仓',
   '使用 SQL、Python、ETL、数据仓库和 Airflow 构建用户行为数仓，负责模型设计与数据质量。',
   '任务延迟降低 45%；数据准确率提升到 99.5%',
   '["SQL","Python","ETL","数据仓库","Airflow","数据质量"]', '[]', 1),
  (9102, 9102, 'PROJECT', '实时数据平台',
   '使用 Spark、Flink、Kafka 建设实时数据平台，支撑业务指标和 BI 看板。',
   '实时链路延迟控制在 5 秒内；支撑 20+ 指标',
   '["Spark","Flink","Kafka","BI","指标"]', '[]', 1),
  (9102, 9102, 'SKILL', '数据技能清单',
   'SQL、Python、Excel、BI、统计、数据质量、调度、Spark、Flink。',
   NULL,
   '["SQL","Python","Excel","BI","统计","数据质量","调度"]', '[]', 1),

  (9103, 9103, 'PROJECT', 'AI 求职助手产品',
   '负责需求分析、用户研究、原型设计和竞品分析，推动 AI 求职助手从 0 到 1 上线。',
   '次周留存提升 18%；核心任务完成率提升 25%',
   '["需求分析","用户研究","原型设计","竞品分析","产品指标","AI 产品"]', '[]', 1),
  (9103, 9103, 'PROJECT', '增长活动与用户反馈',
   '策划用户增长活动，建立用户反馈闭环，和设计、研发、运营协作交付。',
   '活动参与率提升 30%；反馈处理时长缩短 50%',
   '["用户增长","活动策划","项目管理","沟通协作"]', '[]', 1),
  (9103, 9103, 'SKILL', '产品技能清单',
   '需求分析、用户研究、原型设计、竞品分析、产品指标、项目管理、沟通协作。',
   NULL,
   '["需求分析","用户研究","原型设计","竞品分析","产品指标","项目管理"]', '[]', 1);

INSERT INTO user_profiles (user_id, years_experience, highest_degree, target_cities,
                           expected_salary, target_families, seniority)
VALUES
  (9101, 2.0, 'BACHELOR', '["广州"]', '20-30K', '["技术"]', 'MID'),
  (9102, 3.0, 'BACHELOR', '["深圳"]', '25-35K', '["数据"]', 'MID'),
  (9103, 3.0, 'BACHELOR', '["广州"]', '20-30K', '["产品"]', 'MID');

SELECT u.id, u.nickname, r.name AS resume_name,
       (SELECT COUNT(*) FROM resume_items i WHERE i.user_id = u.id AND i.resume_id = r.id
        AND i.deleted_at IS NULL) AS item_count
FROM users u
JOIN resumes r ON r.user_id = u.id AND r.is_current = 1
WHERE u.id IN (9101, 9102, 9103)
ORDER BY u.id;
