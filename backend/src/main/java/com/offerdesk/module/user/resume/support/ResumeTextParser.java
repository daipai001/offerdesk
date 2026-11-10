package com.offerdesk.module.user.resume.support;

import com.offerdesk.module.user.resume.domain.dto.ResumeImportItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 简历文本规则解析器：按常见简历段落抽取项目、实习、技能、奖项候选条目。
 * 只做确定性抽取，识别不到时返回空列表，由调用方提示用户手动补充。
 */
@Service
public class ResumeTextParser {

    // 先尽量多收行，合并阶段会把同一段经历收敛成一条，再统一限制到 20 条；
    // 如果这里先截断，长简历尾部的经历会在合并前就丢失。
    private static final int MAX_ITEMS = 80;
    private static final int MAX_CONTENT = 500;
    private static final Pattern HEADING = Pattern.compile(
            "^(工作经历|工作经验|项目经历|项目经验|实习经历|实习经验|专业技能|技能清单|技能|技术栈|"
                    + "教育经历|教育背景|证书|获奖经历|获奖情况|荣誉奖项|荣誉)[:：]?$");
    private static final Pattern BULLET = Pattern.compile("^[\\s\\u3000•·●○◦\\-—*\\d]{1,3}[、.．)）]?\\s*");
    private static final Pattern METRIC = Pattern.compile(
            "\\d+(?:\\.\\d+)?%|\\d+(?:\\.\\d+)?\\s*(?:万|亿|k|K)\\+?|QPS\\s*\\d+|日活\\s*\\d+");
    private static final Pattern CONTACT = Pattern.compile(
            "(@|电话|手机|邮箱|微信|身份证|求职意向|联系方式)");

    private static final Map<String, String> SKILLS = skillMap();

    public List<ResumeImportItem> parse(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<ResumeImportItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String section = null;

        for (String rawLine : text.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
            String line = rawLine.replace('\u3000', ' ').trim();
            if (line.isEmpty()) {
                continue;
            }
            // 段落标题可能很短（如「技能」），必须在长度过滤之前识别。
            String heading = detectSection(line);
            if (heading != null) {
                section = heading;
                continue;
            }
            if ("EDUCATION".equals(section)) {
                continue;
            }
            if (line.length() < 6) {
                continue;
            }
            // 短行且只含联系方式时跳过；正文里夹带联系方式的行保留，交给脱敏处理。
            if (line.length() < 30 && CONTACT.matcher(line).find()) {
                continue;
            }
            if (line.length() > MAX_CONTENT) {
                line = line.substring(0, MAX_CONTENT);
            }
            String body = BULLET.matcher(line).replaceFirst("").trim();
            if (body.length() < 6) {
                continue;
            }
            String category = section != null ? section : inferCategory(body);
            String dedupe = category + "|" + body.toLowerCase(Locale.ROOT);
            if (!seen.add(dedupe)) {
                continue;
            }
            items.add(buildItem(category, body));
            if (items.size() >= MAX_ITEMS) {
                break;
            }
        }

        if (items.isEmpty()) {
            List<String> tags = extractTags(text);
            if (!tags.isEmpty()) {
                items.add(new ResumeImportItem("SKILL", "技能关键词",
                        String.join("、", tags), null, tags));
            }
        }
        return items;
    }

    /** 段落标题归一成能力库分类。 */
    private String detectSection(String line) {
        Matcher matcher = HEADING.matcher(line);
        if (!matcher.matches()) {
            return null;
        }
        String heading = matcher.group(1);
        if (heading.contains("教育")) {
            // 教育经历不作为能力条目，整段跳过。
            return "EDUCATION";
        }
        if (heading.contains("实习") || heading.contains("工作")) {
            return "INTERNSHIP";
        }
        if (heading.contains("技能") || heading.contains("技术栈")) {
            return "SKILL";
        }
        if (heading.contains("教育") || heading.contains("证书")
                || heading.contains("获奖") || heading.contains("荣誉")) {
            return "AWARD";
        }
        return "PROJECT";
    }

    private String inferCategory(String line) {
        if (line.contains("实习")) {
            return "INTERNSHIP";
        }
        if (line.contains("获奖") || line.contains("证书") || line.contains("荣誉")) {
            return "AWARD";
        }
        if (line.matches(".*(熟悉|掌握|精通|了解|技能|技术栈).*") && !line.matches(".*\\d.*")) {
            return "SKILL";
        }
        return "PROJECT";
    }

    private ResumeImportItem buildItem(String category, String body) {
        if ("AWARD".equals(category)) {
            String awardTitle = awardTitle(body);
            if (awardTitle != null) {
                return new ResumeImportItem(category, awardTitle, body, metric(body), extractTags(body));
            }
        }
        String title;
        String content = body;
        int colon = firstColon(body);
        if (colon > 0 && colon <= 30 && body.length() - colon >= 4) {
            title = body.substring(0, colon).trim();
            content = body.substring(colon + 1).trim();
        } else {
            title = firstClause(body);
        }
        if (title.isBlank()) {
            title = content.length() > 24 ? content.substring(0, 24) : content;
        }
        return new ResumeImportItem(category, title, content, metric(content), extractTags(content));
    }

    /** 奖项行常见「2025 年上学期，…，获 XX 三等奖。」，标题取「获」后面的奖项名。 */
    private String awardTitle(String body) {
        int index = body.lastIndexOf("获");
        if (index < 0) {
            return null;
        }
        String title = body.substring(index + 1).replaceAll("[\\s\\u00A0\\u3000]+", " ").trim();
        title = title.split("[。；;，,]", 2)[0].trim();
        if (title.length() < 2 || title.length() > 60) {
            return null;
        }
        return title;
    }

    private int firstColon(String text) {
        int cn = text.indexOf('：');
        int en = text.indexOf(':');
        if (cn < 0) return en;
        if (en < 0) return cn;
        return Math.min(cn, en);
    }

    private String firstClause(String text) {
        String[] parts = text.split("[，,。；;]", 2);
        String clause = parts[0].trim();
        return clause.length() > 30 ? clause.substring(0, 30) : clause;
    }

    private String metric(String content) {
        Matcher matcher = METRIC.matcher(content);
        return matcher.find() ? matcher.group() : null;
    }

    private List<String> extractTags(String content) {
        String lower = content.toLowerCase(Locale.ROOT);
        List<String> tags = new ArrayList<>();
        for (Map.Entry<String, String> entry : SKILLS.entrySet()) {
            if (matchesSkill(lower, entry.getKey()) && !tags.contains(entry.getValue())) {
                tags.add(entry.getValue());
            }
            if (tags.size() >= 10) {
                break;
            }
        }
        return tags;
    }

    /** 英文技能按单词边界匹配，避免 MySQL 里误命中 SQL；中文技能用包含匹配。 */
    private boolean matchesSkill(String lower, String key) {
        if (key.matches("[a-z0-9+#.]+")) {
            return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(key) + "(?![a-z0-9])")
                    .matcher(lower).find();
        }
        return lower.contains(key);
    }

    private static Map<String, String> skillMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("java", "Java");
        map.put("spring", "Spring");
        map.put("mysql", "MySQL");
        map.put("redis", "Redis");
        map.put("kafka", "Kafka");
        map.put("rabbitmq", "RabbitMQ");
        map.put("mybatis", "MyBatis");
        map.put("docker", "Docker");
        map.put("kubernetes", "Kubernetes");
        map.put("k8s", "Kubernetes");
        map.put("linux", "Linux");
        map.put("python", "Python");
        map.put("golang", "Go");
        map.put("go语言", "Go");
        map.put("sql", "SQL");
        map.put("git", "Git");
        map.put("分布式", "分布式");
        map.put("高并发", "高并发");
        map.put("微服务", "微服务");
        map.put("数据分析", "数据分析");
        map.put("机器学习", "机器学习");
        map.put("算法", "算法");
        map.put("前端", "前端");
        map.put("后端", "后端");
        map.put("测试", "测试");
        map.put("运维", "运维");
        map.put("产品", "产品");
        map.put("运营", "运营");
        map.put("figma", "Figma");
        map.put("excel", "Excel");
        return map;
    }
}
